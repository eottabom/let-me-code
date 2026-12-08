#!/usr/bin/env bash
# 1 GiB Docker 메모리 제한에서 기본 CDS, AppCDS, JVM AOT 캐시의 Ready 직후 메모리를 비교한다.
source "$(dirname "$0")/lib.sh"

MEMORY_REPEAT="${MEMORY_REPEAT:-10}"
METRICS="$OUT_DIR/14-jvm-aot-docker-memory.metrics.tsv"
WORK_DIR="$(mktemp -d "$OUT_DIR/aot-docker-memory.XXXXXX")"
EXTRACTED="$WORK_DIR/application"
IMAGE="spring-boot-startup-memory-extractor:local"
HEAP_FLAGS=(-XX:InitialRAMPercentage=70 -XX:MaxRAMPercentage=70)
CONTAINER_ID=""

cleanup() {
    if [ -n "$CONTAINER_ID" ]; then docker rm -f "$CONTAINER_ID" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT

printf 'mode\trun\tprocess_kib\tcontainer_bytes\n' >"$METRICS"
exec > >(tee "$OUT_DIR/14-jvm-aot-docker-memory.txt") 2>&1
log "JAR SHA-256: $(shasum -a 256 "$JAR" | awk '{print $1}')"

docker build --quiet --target extractor -f "$DEMO_DIR/Dockerfile.aot-cache" \
    -t "$IMAGE" "$DEMO_DIR/app/build/libs" >/dev/null
mkdir -p "$EXTRACTED"
CONTAINER_ID="$(docker create "$IMAGE")"
docker cp "$CONTAINER_ID:/extracted/." "$EXTRACTED"
docker rm "$CONTAINER_ID" >/dev/null
CONTAINER_ID=""

docker_run() {
    docker run --rm --memory=1g --memory-swap=1g --network=none \
        --mount "type=bind,source=$EXTRACTED,target=/application" \
        -w /application eclipse-temurin:25-jre "$@"
}

log "컨테이너 제한: 1 GiB, 시작/최대 힙: 제한의 70%"
docker_run java "${HEAP_FLAGS[@]}" -XX:+PrintFlagsFinal -version 2>&1 \
    | awk '/InitialHeapSize[[:space:]]+=|MaxHeapSize[[:space:]]+=/ {print $2, $4}'

docker_run java "${HEAP_FLAGS[@]}" -XX:ArchiveClassesAtExit=application.jsa \
    -Dspring.context.exit=onRefresh -jar application.jar \
    >"$OUT_DIR/14-jvm-aot-docker-memory.cds-training.txt" 2>&1
docker_run java "${HEAP_FLAGS[@]}" -XX:AOTCacheOutput=application.aot \
    -Dspring.context.exit=onRefresh -jar application.jar \
    >"$OUT_DIR/14-jvm-aot-docker-memory.aot-training.txt" 2>&1
test -s "$EXTRACTED/application.jsa"
test -s "$EXTRACTED/application.aot"

docker_run java "${HEAP_FLAGS[@]}" -Xshare:on -XX:SharedArchiveFile=application.jsa \
    -Xlog:cds=info -Dspring.context.exit=onRefresh -jar application.jar \
    >"$OUT_DIR/14-jvm-aot-docker-memory.cds-check.txt" 2>&1
grep -q 'Opened shared archive file application.jsa' "$OUT_DIR/14-jvm-aot-docker-memory.cds-check.txt"
if grep -q 'Unable to use shared archive' "$OUT_DIR/14-jvm-aot-docker-memory.cds-check.txt"; then
    echo "AppCDS 아카이브를 사용할 수 없다" >&2
    exit 1
fi
docker_run java "${HEAP_FLAGS[@]}" -XX:AOTCache=application.aot -XX:AOTMode=on \
    -Xlog:aot=info -Dspring.context.exit=onRefresh -jar application.jar \
    >"$OUT_DIR/14-jvm-aot-docker-memory.aot-check.txt" 2>&1
grep -q 'Using AOT-linked classes: true' "$OUT_DIR/14-jvm-aot-docker-memory.aot-check.txt"

measure() {
    local mode="$1" run="$2" flags=() process_kib container_bytes
    case "$mode" in
        default) flags=(-Xshare:auto) ;;
        appcds) flags=(-Xshare:on -XX:SharedArchiveFile=application.jsa) ;;
        aotcache) flags=(-XX:AOTCache=application.aot) ;;
        *) echo "알 수 없는 모드: $mode" >&2; return 1 ;;
    esac
    CONTAINER_ID="$(docker run -d --rm --memory=1g --memory-swap=1g --network=none \
        --mount "type=bind,source=$EXTRACTED,target=/application" \
        -w /application eclipse-temurin:25-jre \
        java "${HEAP_FLAGS[@]}" "${flags[@]}" -jar application.jar)"
    for _ in $(seq 1 600); do
        if docker logs "$CONTAINER_ID" 2>&1 | grep -q 'ApplicationReadyEvent'; then break; fi
        sleep 0.1
    done
    docker logs "$CONTAINER_ID" 2>&1 | grep -q 'ApplicationReadyEvent'
    sleep 0.5
    process_kib="$(docker exec "$CONTAINER_ID" awk '/^VmRSS:/ {print $2}' /proc/1/status)"
    container_bytes="$(docker exec "$CONTAINER_ID" cat /sys/fs/cgroup/memory.current)"
    test "$(docker exec "$CONTAINER_ID" cat /sys/fs/cgroup/memory.max)" = 1073741824
    if [ "$run" != discard ]; then
        printf '%s\t%s\t%s\t%s\n' "$mode" "$run" "$process_kib" "$container_bytes" >>"$METRICS"
        log "$mode $run/$MEMORY_REPEAT: process=${process_kib} KiB, container=${container_bytes} B"
    fi
    docker rm -f "$CONTAINER_ID" >/dev/null
    CONTAINER_ID=""
}

log "조건별 첫 실행을 제외하고 Ready 로그 0.5초 뒤 프로세스 및 컨테이너 메모리 측정"
for mode in default appcds aotcache; do measure "$mode" discard; done
for run in $(seq 1 "$MEMORY_REPEAT"); do
    case "$((run % 3))" in
        1) modes=(default appcds aotcache) ;;
        2) modes=(appcds aotcache default) ;;
        0) modes=(aotcache default appcds) ;;
    esac
    for mode in "${modes[@]}"; do measure "$mode" "$run"; done
done

log "Ready 직후 프로세스 메모리 (MiB)"
awk 'NR > 1 {printf "%s\t%.3f\n", $1, $3 / 1024}' "$METRICS" | summarize /dev/stdin
log "Ready 직후 컨테이너 메모리 (MiB)"
awk 'NR > 1 {printf "%s\t%.3f\n", $1, $4 / 1048576}' "$METRICS" | summarize /dev/stdin
