#!/usr/bin/env bash
set -euo pipefail
umask 077
source "$(dirname -- "$0")/common.sh"
[[ $# -ge 2 && $# -le 5 ]] || die '用法: generate.sh 新样本目录 行数 [会员数 [脏行基点 [起始日偏移]]]'
out=$(realpath -m -- "$1")
rows=$2 members=${3:-100000} dirty_bps=${4:-200} day_offset=${5:-0}
integer_in_range "$rows" 1 1000000
integer_in_range "$members" 1 1000000
integer_in_range "$dirty_bps" 0 10000
integer_in_range "$day_offset" 0 365
[[ ! -e $out ]] || die "样本目录已存在: $out"
mkdir -p -- "$(dirname -- "$out")"
stage=$(mktemp -d -- "$out.partial.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT

cd "$REPO_DIR"
./mvnw -q dependency:build-classpath -DincludeScope=runtime "-Dmdep.outputFile=$stage/classpath"
mkdir "$stage/tmp"
env -u JAVA_TOOL_OPTIONS -u JDK_JAVA_OPTIONS -u _JAVA_OPTIONS SOURCE_DATE_EPOCH=1704067200 TZ=UTC java -Xmx256m -Duser.timezone=UTC "-Djava.io.tmpdir=$stage/tmp" \
    --class-path "$(cat "$stage/classpath")" "$BENCH_DIR/SpeechSamples.java" "$stage" "$rows" "$members" "$dirty_bps" "$day_offset"
rm -r -- "$stage/classpath" "$stage/tmp"
(
    cd "$stage"
    sha256sum speech-samples.csv speech-samples.xlsx > SHA256SUMS
    printf 'rows=%s\nmembers=%s\ndirty_bps=%s\ndirty_rows=%s\n' \
        "$rows" "$members" "$dirty_bps" "$((rows * dirty_bps / 10000))" > samples.properties
    printf 'day_offset=%s\n' "$day_offset" >> samples.properties
)
mv -T -- "$stage" "$out"
