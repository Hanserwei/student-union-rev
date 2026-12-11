# 供本目录的 Bash 入口共享。数据库身份和回环地址固定，避免继承开发库的 DB_URL。
BENCH_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
REPO_DIR=$(cd -- "$BENCH_DIR/../.." && pwd)
PERF_DB_PORT=${PERF_DB_PORT:-55432}
PERF_HTTP_PORT=${PERF_HTTP_PORT:-18080}
PERF_GC=${PERF_GC:-G1}
PERF_DB=student_union_perf
CONTAINER_NAME="student-union-perf-pg-$PERF_DB_PORT"
OWNER_LABEL=org.studentunion.benchmark
FIXTURE_VERSION=transfer-v1
PROFILE_KNOBS=(PERF_GC DB_POOL_MAX_SIZE PERF_READ_STRATEGY PERF_FETCH_SIZE PERF_SHEET_ROWS PERF_WRITE_STRATEGY
    PERF_BATCH_SIZE PERF_EXPORT_CONCURRENCY PERF_IMPORT_CONCURRENCY PERF_QUEUE_CAPACITY
    PERF_UPLOAD_SIZE PERF_REQUEST_SIZE)
# 用启动参数覆盖内置 profile，避免同名本地 JFC 被 JDK 当作内置配置解析。
PERF_RECORDING='name=perf,filename=profile.jfr,settings=profile,dumponexit=true'
PERF_RECORDING+=',jdk.InitialEnvironmentVariable#enabled=false,jdk.SystemProcess#enabled=false'
PERF_RECORDING+=',jdk.VirtualThreadPinned#enabled=true,jdk.VirtualThreadPinned#threshold=0ms'

die() { echo "$*" >&2; exit 1; }

recording_summary() {
    local file=$1 output=$2 jfr_bin=${3:-jfr}
    "$jfr_bin" summary "$file" > "$output" || return 1
    # 归档判定以实际事件计数为准，配置文件内容无法证明 JVM 使用了该设置。
    awk '$1 == "jdk.InitialEnvironmentVariable" || $1 == "jdk.SystemProcess" { seen++; if ($2 != 0) bad = 1 }
        END { exit !(seen == 2 && !bad) }' "$output" || { echo 'JFR 环境或宿主进程事件检查失败' >&2; return 1; }
}

integer_in_range() {
    [[ $1 =~ ^(0|[1-9][0-9]{0,8})$ ]] && (( $1 >= $2 && $1 <= $3 )) ||
        die "参数 $1 须为 $2 至 $3 之间的十进制整数"
}

integer_in_range "$PERF_DB_PORT" 1 65535
integer_in_range "$PERF_HTTP_PORT" 1 65535

container_engine() {
    if [[ -n ${PERF_CONTAINER_ENGINE:-} ]]; then
        echo "$PERF_CONTAINER_ENGINE"
    elif command -v podman >/dev/null; then
        echo podman
    else
        echo docker
    fi
}

# 取不可变容器 ID，后续清理不依赖可能被重新占用的名称。
owned_container() {
    local engine=$1 inspected label id
    inspected=$("$engine" inspect --type container --format \
        "{{index .Config.Labels \"$OWNER_LABEL\"}} {{.Id}}" "$CONTAINER_NAME") || return 1
    read -r label id <<<"$inspected"
    [[ $label == "$FIXTURE_VERSION" && -n $id ]] || die "同名容器缺少压测标签，已停止"
    echo "$id"
}

application_jar() {
    if [[ -n ${PERF_BENCHMARK_JAR:-} ]]; then
        local pinned=$PERF_BENCHMARK_JAR
        [[ $pinned == /* ]] || pinned="$REPO_DIR/$pinned"
        [[ -f $pinned && -r $pinned ]] || die "无法读取指定的压测 JAR: $pinned"
        realpath -- "$pinned"
        return
    fi
    local jars=("$REPO_DIR"/target/student-union-backend-*.jar)
    [[ ${#jars[@]} == 1 && -f ${jars[0]} ]] || die '请先在仓库根目录执行 ./mvnw -DskipTests package'
    echo "${jars[0]}"
}
