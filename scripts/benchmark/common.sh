# 供本目录的 Bash 入口共享。数据库身份和回环地址固定，避免继承开发库的 DB_URL。
BENCH_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
REPO_DIR=$(cd -- "$BENCH_DIR/../.." && pwd)
PERF_DB_PORT=${PERF_DB_PORT:-55432}
PERF_HTTP_PORT=${PERF_HTTP_PORT:-18080}
PERF_DB=student_union_perf
CONTAINER_NAME="student-union-perf-pg-$PERF_DB_PORT"
OWNER_LABEL=org.studentunion.benchmark
FIXTURE_VERSION=transfer-v1
PROFILE_KNOBS=(DB_POOL_MAX_SIZE PERF_READ_STRATEGY PERF_FETCH_SIZE PERF_SHEET_ROWS PERF_WRITE_STRATEGY
    PERF_BATCH_SIZE PERF_EXPORT_CONCURRENCY PERF_IMPORT_CONCURRENCY PERF_QUEUE_CAPACITY
    PERF_UPLOAD_SIZE PERF_REQUEST_SIZE)

die() { echo "$*" >&2; exit 1; }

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
    local jars=("$REPO_DIR"/target/student-union-backend-*.jar)
    [[ ${#jars[@]} == 1 && -f ${jars[0]} ]] || die '请先在仓库根目录执行 ./mvnw -DskipTests package'
    echo "${jars[0]}"
}
