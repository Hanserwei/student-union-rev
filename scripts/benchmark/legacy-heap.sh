#!/usr/bin/env bash
set -euo pipefail
umask 077
source "$(dirname -- "$0")/common.sh"

self_test=false
if [[ ${1:-} == --self-test && $# == 1 ]]; then
    self_test=true
else
    [[ $# -ge 2 && $# -le 3 ]] || die '用法: legacy-heap.sh 新目录 行数 [单表总行数] | --self-test'
    : "${PERF_DB_PASSWORD:?请设置压测数据库密码}"
    out=$(realpath -m -- "$1")
    rows=$2 sheet_rows=${3:-500000}
    integer_in_range "$rows" 1 2000000
    integer_in_range "$sheet_rows" 2 1048576
    [[ ! -e $out ]] || die "实验目录已存在: $out"
    mkdir -p -- "$(dirname -- "$out")"
    mkdir -- "$out"
fi

jdk=$(dirname -- "$(dirname -- "$(readlink -f -- "$(command -v java)")")")
clean_env=(env -i PATH=/usr/bin:/bin "HOME=${HOME:-/}" TZ=UTC)

jar=$(application_jar)
tmp=$(mktemp -d)
cleanup() {
    if [[ -n ${java_pid:-} ]]; then
        kill -TERM "$java_pid" 2>/dev/null || :
        wait "$java_pid" 2>/dev/null || :
    fi
    if [[ -n ${sampler_pid:-} ]]; then
        wait "$sampler_pid" 2>/dev/null || :
    fi
    rm -rf -- "$tmp"
}
trap cleanup EXIT
trap 'exit 143' TERM
trap 'exit 130' INT
unzip -q "$jar" 'BOOT-INF/lib/*' -d "$tmp"
mkdir "$tmp/classes"
classpath="$tmp/BOOT-INF/lib/*"
"${clean_env[@]}" "$jdk/bin/javac" -encoding UTF-8 -cp "$classpath" \
    -d "$tmp/classes" "$BENCH_DIR/LegacyAuditExcel.java"
classpath="$tmp/classes:$classpath"
if "$self_test"; then
    "${clean_env[@]}" "$jdk/bin/java" -cp "$classpath" benchmark.LegacyAuditExcel --self-test
    exit
fi

sha256sum "$jar" > "$out/application-jar.sha256"
printf 'requested_rows=%s\nsheet_rows=%s\nfetch_size=2000\nheap=-Xms512m -Xmx512m\ngc=G1\n' \
    "$rows" "$sheet_rows" > "$out/config.txt"
"${clean_env[@]}" "$jdk/bin/java" -version 2> "$out/java-version.txt"
printf 'jfr=%s\n' "$PERF_RECORDING" >> "$out/config.txt"
# 使用相对 JFR 文件名，避免绝对目录名中的逗号被 JVM 解释为录制参数分隔符。
started_at=$(date +%s)
set +e
(
    cd "$out"
    exec "${clean_env[@]}" "$jdk/bin/java" \
        -Xms512m -Xmx512m -XX:+UseG1GC -Duser.timezone=UTC \
        '-Xlog:gc*:file=gc.log:time,uptime,level,tags' \
        "-XX:StartFlightRecording=$PERF_RECORDING" \
        -cp "$classpath" benchmark.LegacyAuditExcel "$out/audit.xlsx" "$rows" "$PERF_DB_PORT" "$sheet_rows" \
        < <(printf '%s' "$PERF_DB_PASSWORD")
) > "$out/stdout.log" 2> "$out/stderr.log" &
java_pid=$!
: > "$out/jstat-utc.txt"
# jstat 可能早于 JVM 性能计数器就绪；重试只影响采样，不改变实验进程的退出码。
(
    while kill -0 "$java_pid" 2>/dev/null; do
        "${clean_env[@]}" "$jdk/bin/jstat" -gc -t "$java_pid" 1000 | \
            awk -v timestamps="$out/jstat-utc.txt" '
                { print; fflush() }
                $1 ~ /^[0-9]+([.][0-9]+)?$/ {
                    command = "date -u +%Y-%m-%dT%H:%M:%S.%NZ"
                    if ((command | getline utc) != 1) exit 1
                    close(command)
                    print utc >> timestamps
                    fflush(timestamps)
                }
            ' && break
        kill -0 "$java_pid" 2>/dev/null || break
        sleep 0.2
    done
) > "$out/jstat-raw.txt" 2> "$out/jstat-error.txt" &
sampler_pid=$!
wait "$java_pid"
status=$?
java_pid=
wait "$sampler_pid"
printf '%s\n' "$?" > "$out/jstat-exit-code.txt"
sampler_pid=
# jstat 的 U 列单位是 KiB；仅汇总堆中幸存区、Eden 和老年代，原始列同时保留。
awk -v max_elapsed="$(( $(date +%s) - started_at + 2 ))" -v timestamps="$out/jstat-utc.txt" '
    $1 == "Timestamp" {
        for (i = 1; i <= NF; i++) col[$i] = i
        if (!("S0U" in col && "S1U" in col && "EU" in col && "OU" in col)) exit 1
        printf "utc,elapsed_seconds,heap_used_bytes"
        for (i = 1; i <= NF; i++) printf ",raw_%s", $i
        print ""
        next
    }
    # JVM 启动瞬间的时间基准尚未初始化时，jstat 可能输出接近 Unix 时间的伪耗时。
    col["Timestamp"] && $1 ~ /^[0-9]+([.][0-9]+)?$/ {
        if ((getline utc < timestamps) != 1) exit 1
        if ($1 > max_elapsed) next
        used = ($(col["S0U"]) + $(col["S1U"]) + $(col["EU"]) + $(col["OU"])) * 1024
        samples++
        printf "%s,%s,%.0f", utc, $(col["Timestamp"]), used
        for (i = 1; i <= NF; i++) printf ",%s", $i
        print ""
    }
    END { if (!samples) exit 1 }
' "$out/jstat-raw.txt" > "$out/heap.csv"
printf '%s\n' "$?" > "$out/heap-csv-exit-code.txt"
printf '%s\n' "$status" > "$out/exit-code.txt"
recording_summary "$out/profile.jfr" "$out/jfr-summary.txt" "$jdk/bin/jfr" 2> "$out/jfr-summary-error.txt"
summary_status=$?
printf '%s\n' "$summary_status" > "$out/jfr-summary-exit-code.txt"
((summary_status == 0)) || exit 2
exit "$status"
