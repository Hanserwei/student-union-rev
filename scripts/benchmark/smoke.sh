#!/usr/bin/env bash
# 以正常登录、CSRF、上传、后台执行和下载链路验收两份十万行任务。
set -euo pipefail
umask 077
source "$(dirname -- "$0")/common.sh"
[[ $# == 1 ]] || die '用法: smoke.sh 新验收目录'
format=${PERF_INPUT_FORMAT:-xlsx}
[[ $format == xlsx || $format == csv ]] || die 'PERF_INPUT_FORMAT 须为 xlsx 或 csv'
out=$(realpath -m -- "$1")
mkdir -p -- "$(dirname -- "$out")"
mkdir -m 700 -- "$out"
secrets=$(mktemp -d)
database_up=false
app_pid=''
sampler_pid=''
cleanup() {
    if [[ -n $sampler_pid ]]; then kill -TERM "$sampler_pid" 2>/dev/null || true; wait "$sampler_pid" || true; fi
    if [[ -n $app_pid ]]; then kill -TERM "$app_pid" 2>/dev/null || true; wait "$app_pid" || true; fi
    rm -r -- "$secrets"
    if [[ $database_up == true ]]; then "$BENCH_DIR/db.sh" down; fi
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# 密码只在本轮隔离库和 0700 临时目录中使用，不写入可交付产物。
export PERF_DB_PASSWORD=${PERF_DB_PASSWORD:-$(python3 -c 'import secrets; print(secrets.token_hex(24))')}
export PERF_ADMIN_PASSWORD="Bench9$(python3 -c 'import secrets; print(secrets.token_hex(16))')"
export PERF_HTTP_PORT PERF_DB_PORT
export PERF_SHEET_ROWS=${PERF_SHEET_ROWS:-50001}
cd "$REPO_DIR"
if [[ -z ${PERF_BENCHMARK_JAR:-} ]]; then ./mvnw -q -DskipTests package; fi
"$BENCH_DIR/generate.sh" "$out/samples" 100000 100000 200
"$BENCH_DIR/db.sh" up
database_up=true
"$BENCH_DIR/start.sh" "$out/run" "${PERF_HEAP:-512m}" &
app_pid=$!
base="http://localhost:$PERF_HTTP_PORT"
http=(curl --noproxy '*' --resolve "localhost:$PERF_HTTP_PORT:127.0.0.1" -fsS --connect-timeout 3 --max-time 120)
for ((i=0; i<120; i++)); do
    kill -0 "$app_pid" || die "应用启动失败，请查看 $out/run/application.log"
    if grep -qs 'Started StudentUnionApplication' "$out/run/application.log" &&
        "${http[@]}" "$base/actuator/health" >/dev/null 2>&1; then break; fi
    sleep 1
done
((i < 120)) || die '等待 perf 应用就绪超时'
"$BENCH_DIR/db.sh" seed 100000 100000 > "$out/seed.txt"

cookies="$secrets/cookies"
session=("${http[@]}" -c "$cookies" -b "$cookies")
xsrf() { awk '$6 == "XSRF-TOKEN" {print $7}' "$cookies"; }
"${session[@]}" "$base/api/v1/public/ping" >/dev/null
jq -n '{username:"perf_operator", password:env.PERF_ADMIN_PASSWORD}' |
    "${session[@]}" -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
        --data-binary @- "$base/api/v1/public/auth/login" >/dev/null
"${session[@]}" "$base/api/v1/public/ping" >/dev/null
jobs="$base/api/v1/admin/data-transfer/jobs"

"$BENCH_DIR/sample.py" "$out/run" &
sampler_pid=$!
for ((i=0; i<20; i++)); do
    kill -0 "$sampler_pid" || die '采样器未就绪'
    [[ -s $out/run/metrics.csv ]] && break
    sleep 1
done
[[ -s $out/run/metrics.csv ]] || die '等待指标首行超时'

# 每次覆盖终态 JSON，失败也能查看任务原因。用限定时间窗排除提交任务本身产生的审计。
await_job() {
    local id=$1 file=$2 status
    for ((n=0; n<600; n++)); do
        kill -0 "$sampler_pid" || die '采样器意外退出'
        "${session[@]}" "$jobs/$id" > "$file"
        status=$(jq -er .status "$file")
        case $status in
            SUCCEEDED) return ;;
            PENDING|RUNNING) sleep 1 ;;
            *) die "任务状态为 $status，见 $file" ;;
        esac
    done
    die "等待任务 $id 超时"
}
export_id=$("${session[@]}" -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
    --data '{"dataset":"audit-logs","format":"XLSX","from":"2024-01-01T00:00:00Z","to":"2025-01-01T00:00:00Z"}' \
    "$jobs/exports" | jq -er .id)
await_job "$export_id" "$out/export-job.json"
jq -e '.processedRows == 100000 and .failedRows == 0 and .resultAvailable' "$out/export-job.json" >/dev/null
"${session[@]}" "$jobs/$export_id/result" -o "$out/audit.xlsx"

import_id=$(cd "$out/samples" && "${session[@]}" -H "X-XSRF-TOKEN: $(xsrf)" -F "file=@speech-samples.$format" \
    "$jobs/imports/speech-samples" | jq -er .id)
await_job "$import_id" "$out/import-job.json"
jq -e '.processedRows == 100000 and .failedRows == 2000 and .errorsAvailable' "$out/import-job.json" >/dev/null
"${session[@]}" "$jobs/$import_id/errors" -o "$out/errors.xlsx"

kill -TERM "$sampler_pid"
wait "$sampler_pid"
sampler_pid=''
engine=$(container_engine)
db_id=$(owned_container "$engine")
written=$("$engine" exec "$db_id" psql -X -w -qAt -v ON_ERROR_STOP=1 -U "$PERF_DB" -d "$PERF_DB" \
    -c "SELECT count(*) FROM speech_daily_stat WHERE synced_at = timestamptz '2024-01-01 12:00:00 UTC'")
[[ $written == 98000 ]] || die "预期 98000 条有效采样落库，实际 $written"
printf 'written_rows=%s\n' "$written" > "$out/import-db.txt"
kill -TERM "$app_pid"
wait "$app_pid" || [[ $? == 143 ]]
app_pid=''
recording_summary "$out/run/profile.jfr" "$out/run/jfr-summary.txt"
"$BENCH_DIR/verify.py" "$out"
echo "十万行验收通过，产物位于 $out"
