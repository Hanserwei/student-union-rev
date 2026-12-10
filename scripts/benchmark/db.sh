#!/usr/bin/env bash
set -euo pipefail
source "$(dirname -- "$0")/common.sh"
engine=$(container_engine)

# PostgreSQL 19.0-alpine 的多架构索引，标签日后重建时仍可还原同一镜像。
image=docker.io/library/postgres@sha256:cac45fb483caee3668946088a1c0532db89d5285c28dbfeac889b4068296e06f

up() (
    : "${PERF_DB_PASSWORD:?请为本次独立压测设置 PERF_DB_PASSWORD}"
    local id=''
    trap 'if [[ -n $id ]]; then "$engine" stop "$id" >/dev/null; fi' EXIT
    id=$(POSTGRES_PASSWORD=$PERF_DB_PASSWORD "$engine" run -d --rm --name "$CONTAINER_NAME" \
        --label "$OWNER_LABEL=$FIXTURE_VERSION" -p "127.0.0.1:$PERF_DB_PORT:5432" \
        -e POSTGRES_PASSWORD -e POSTGRES_DB="$PERF_DB" -e POSTGRES_USER="$PERF_DB" \
        -e 'POSTGRES_INITDB_ARGS=--locale=C --encoding=UTF8' "$image" \
        -c student_union.benchmark="$FIXTURE_VERSION")
    # 初始化阶段的临时 postmaster 只监听 Unix socket，TCP ready 才是最终服务。
    for ((attempt=0; attempt<90; attempt++)); do
        if "$engine" exec "$id" pg_isready -q -h 127.0.0.1 -U "$PERF_DB" -d "$PERF_DB"; then
            echo "$CONTAINER_NAME 已就绪（127.0.0.1:$PERF_DB_PORT）"
            trap - EXIT
            return
        fi
        sleep 1
    done
    die "压测 PostgreSQL 未就绪"
)

down() {
    local id
    id=$(owned_container "$engine")
    "$engine" stop "$id" >/dev/null
}

case ${1:-} in
    up) up ;;
    down) down ;;
    reset)
        : "${PERF_DB_PASSWORD:?请设置 PERF_DB_PASSWORD}"
        down
        up
        ;;
    seed)
        [[ $# -ge 2 && $# -le 3 ]] || die '用法: db.sh seed 审计行数 [会员数]'
        rows=$2 members=${3:-100000}
        integer_in_range "$rows" 1 2000000
        integer_in_range "$members" 1 1000000
        id=$(owned_container "$engine")
        "$engine" exec -i "$id" psql -X -w -U "$PERF_DB" -d "$PERF_DB" -v ON_ERROR_STOP=1 \
            -v rows="$rows" -v members="$members" < "$BENCH_DIR/seed.sql"
        ;;
    *) die '用法: db.sh up | seed 审计行数 [会员数] | reset | down' ;;
esac
