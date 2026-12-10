#!/usr/bin/env bash
set -euo pipefail
umask 077
source "$(dirname -- "$0")/common.sh"
[[ $# -ge 1 && $# -le 2 ]] || die '用法: start.sh 新实验目录 [堆大小，如 512m、1g、2g]'
heap=${2:-512m}
[[ $heap =~ ^[1-9][0-9]*[mMgG]$ ]] || die '堆大小须以 m 或 g 为单位'
: "${PERF_DB_PASSWORD:?请设置 PERF_DB_PASSWORD}"
jar=$(application_jar)
java_bin=$(realpath "$(command -v java)")
out=$(realpath -m -- "$1")
mkdir -p -- "$(dirname -- "$out")"
mkdir -m 700 -- "$out"
cd "$out"
mkdir work
"$BENCH_DIR/environment.sh" "$out" > environment.txt
printf 'heap_min_max=%s\ngc=G1\n' "$heap" >> environment.txt
# 只传压测旋钮，避免调用者的生产 Spring/JDBC、Flyway、云存储或 JVM 环境覆盖本次运行。
runtime=("HOME=$HOME" "PATH=$PATH" LANG=C.UTF-8 TZ=UTC "PERF_RUN_DIR=$out"
    "PERF_DB_PORT=$PERF_DB_PORT" "PERF_HTTP_PORT=$PERF_HTTP_PORT" "PERF_DB_PASSWORD=$PERF_DB_PASSWORD")
for key in "${PROFILE_KNOBS[@]}"; do
    if [[ -v $key ]]; then runtime+=("$key=${!key}"); fi
done
if [[ -n ${PERF_ADMIN_PASSWORD:-} ]]; then
    runtime+=(APP_IDENTITY_BOOTSTRAPADMIN_ENABLED=true APP_IDENTITY_BOOTSTRAPADMIN_USERNAME=perf_operator
        "APP_IDENTITY_BOOTSTRAPADMIN_PASSWORD=$PERF_ADMIN_PASSWORD")
fi
# 临时 XML 与任务附件可位于不同卷。只清理由本启动器创建的 /tmp 私有目录。
jvm_tmp=$(mktemp -d /tmp/student-union-perf.XXXXXXXX)
java_pid=''
cleanup() {
    if [[ -n $java_pid ]]; then
        kill -TERM "$java_pid" 2>/dev/null || true
        wait "$java_pid" || true
    fi
    rm -r -- "$jvm_tmp"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
env -i "${runtime[@]}" "$java_bin" "-Xms$heap" "-Xmx$heap" -XX:+UseG1GC \
    "-Djava.io.tmpdir=$jvm_tmp" -Djdk.trackAllThreads=true \
    '-Xlog:gc*,gc+heap=info:file=gc.log:time,uptime,level,tags' \
    '-XX:StartFlightRecording=name=perf,filename=profile.jfr,settings=profile,dumponexit=true,jdk.VirtualThreadPinned#enabled=true,jdk.VirtualThreadPinned#threshold=0ms' \
    -jar "$jar" --spring.profiles.active=perf --spring.config.location=classpath:/ > application.log 2>&1 &
java_pid=$!
printf '{"pid":%d,"db_port":%d,"http_port":%d,"jvm_tmp":"%s"}\n' \
    "$java_pid" "$PERF_DB_PORT" "$PERF_HTTP_PORT" "$jvm_tmp" > run.json
status=0
wait "$java_pid" || status=$?
java_pid=''
exit "$status"
