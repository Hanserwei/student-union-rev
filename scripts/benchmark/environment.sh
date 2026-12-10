#!/usr/bin/env bash
set -euo pipefail
source "$(dirname -- "$0")/common.sh"
[[ $# == 1 && -d $1 ]] || die '用法: environment.sh 实验目录'
: "${PERF_DB_PASSWORD:?请设置 PERF_DB_PASSWORD}"
jar=$(application_jar)
engine=$(container_engine)
id=$(owned_container "$engine")
# 同时校验宿主机发布端口，快照、采样器和 JDBC 必须指向同一个隔离实例。
pg=(psql -X -w -qAt -v ON_ERROR_STOP=1 -h 127.0.0.1 -p "$PERF_DB_PORT" -U "$PERF_DB" -d "$PERF_DB")
export PGPASSWORD=$PERF_DB_PASSWORD PGCONNECT_TIMEOUT=3
unset PGHOSTADDR PGSERVICE PGOPTIONS
[[ $("${pg[@]}" -c "SELECT current_setting('student_union.benchmark', true)") == "$FIXTURE_VERSION" ]] ||
    die '压测数据库标识不匹配'

date -u '+snapshot_utc=%FT%TZ'
git -C "$REPO_DIR" log -1 --format='git_commit=%H'
git -C "$REPO_DIR" status --short
uname -srmo
cat /etc/os-release
printf 'available_cpus=%s\n' "$(nproc)"
lscpu
free -b
lsblk -d -o NAME,MODEL,TYPE,ROTA,TRAN,SIZE
findmnt -T /tmp -o TARGET,SOURCE,FSTYPE
findmnt -T "$1" -o TARGET,SOURCE,FSTYPE
df -B1 /tmp "$1"
env -u JAVA_TOOL_OPTIONS -u JDK_JAVA_OPTIONS -u _JAVA_OPTIONS java --version
"$engine" inspect --type container --format 'postgres_image={{.Config.Image}} postgres_image_id={{.Image}}' "$id"
"${pg[@]}" -c 'SELECT version()'
"${pg[@]}" -F '=' -c "SELECT name, setting || coalesce(unit, '') FROM pg_settings
    WHERE name IN ('shared_buffers','work_mem','max_connections','wal_level','fsync','synchronous_commit') ORDER BY name"
sha256sum "$jar"
unzip -Z1 "$jar" 'BOOT-INF/lib/fesod-sheet-*.jar'
# JAR 内配置给出默认值，只附加实验可调项，凭据不进入环境声明。
unzip -p "$jar" BOOT-INF/classes/application-perf.yml
for key in "${PROFILE_KNOBS[@]}" PERF_DB_PORT PERF_HTTP_PORT; do
    if [[ -v $key ]]; then printf '%s=%s\n' "$key" "${!key}"; fi
done
