#!/usr/bin/env bash
set -euo pipefail
umask 077
source "$(dirname -- "$0")/common.sh"
[[ $# -ge 1 && $# -le 2 ]] || die '用法: start.sh 新实验目录 [堆大小，如 512m、1g、2g]'
heap=${2:-512m}
[[ $heap =~ ^[1-9][0-9]*[mMgG]$ ]] || die '堆大小须以 m 或 g 为单位'
case $PERF_GC in
    G1) gc_name=G1GC; gc_flags=(-XX:+UseG1GC) ;;
    PARALLEL) gc_name=ParallelGC; gc_flags=(-XX:+UseParallelGC) ;;
    ZGC) gc_name='Generational ZGC'; gc_flags=(-XX:+UseZGC) ;;
    GEN_SHENANDOAH) gc_name='Generational Shenandoah'; gc_flags=(-XX:+UseShenandoahGC -XX:ShenandoahGCMode=generational) ;;
    *) die 'PERF_GC 须为 G1、PARALLEL、ZGC 或 GEN_SHENANDOAH' ;;
esac
: "${PERF_DB_PASSWORD:?请设置 PERF_DB_PASSWORD}"
jar=$(application_jar)
java_bin=$(realpath "$(command -v java)")
out=$(realpath -m -- "$1")
mkdir -p -- "$(dirname -- "$out")"
mkdir -m 700 -- "$out"
cd "$out"
mkdir work
"$BENCH_DIR/environment.sh" "$out" > environment.txt
printf 'heap_min_max=%s\ngc=%s\ngc_name=%s\ngc_jvm_args=%s\n' "$heap" "$PERF_GC" "$gc_name" "${gc_flags[*]}" >> environment.txt
engine=$(container_engine)
db_id=$(owned_container "$engine")
pg_pid=$("$engine" inspect --type container --format '{{.State.Pid}}' "$db_id")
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
env -i "${runtime[@]}" "$java_bin" "-Xms$heap" "-Xmx$heap" "${gc_flags[@]}" \
    "-Djava.io.tmpdir=$jvm_tmp" -Djdk.trackAllThreads=true \
    '-Xlog:gc*,gc+heap=info:file=gc.log:time,uptime,level,tags:filecount=0' \
    "-XX:StartFlightRecording=$PERF_RECORDING" \
    -jar "$jar" --spring.profiles.active=perf --spring.config.location=classpath:/ > application.log 2>&1 &
java_pid=$!
jq -n --argjson pid "$java_pid" --argjson db "$PERF_DB_PORT" --argjson http "$PERF_HTTP_PORT" \
    --argjson pg_pid "$pg_pid" --arg tmp "$jvm_tmp" --arg heap "$heap" --arg gc "$PERF_GC" --arg name "$gc_name" \
    '{pid:$pid, db_port:$db, http_port:$http, pg_container_pid:$pg_pid, jvm_tmp:$tmp, heap:$heap,
      gc:$gc, gc_name:$name, gc_jvm_args:$ARGS.positional}' --args -- "${gc_flags[@]}" > run.json
status=0
wait "$java_pid" || status=$?
java_pid=''
exit "$status"
