#!/usr/bin/env bash
# 같은 Spring AOT 생성 코드 포함 JAR 을 일반 실행과 AOT 실행으로 띄워 Ready 직후 메모리를 비교한다.
source "$(dirname "$0")/lib.sh"

MEMORY_REPEAT="${MEMORY_REPEAT:-10}"
METRICS="$OUT_DIR/15-spring-aot-docker-memory.metrics.tsv"
HEAP_FLAGS=(-XX:InitialRAMPercentage=70 -XX:MaxRAMPercentage=70)
CONTAINER_ID=""

cleanup() {
    if [ -n "$CONTAINER_ID" ]; then docker rm -f "$CONTAINER_ID" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT

printf 'mode\trun\tprocess_kib\tcontainer_bytes\tanon_bytes\tfile_bytes\n' >"$METRICS"
exec > >(tee "$OUT_DIR/15-spring-aot-docker-memory.txt") 2>&1
log "JAR SHA-256: $(shasum -a 256 "$JAR" | awk '{print $1}')"
log "컨테이너 제한: 1 GiB, 시작/최대 힙: 제한의 70%"

docker run --rm --memory=1g --memory-swap=1g --network=none \
    --mount "type=bind,source=$JAR,target=/app/application.jar,readonly" \
    -w /app eclipse-temurin:25-jre java "${HEAP_FLAGS[@]}" \
    -XX:+PrintFlagsFinal -version 2>&1 \
    | awk '/InitialHeapSize[[:space:]]+=|MaxHeapSize[[:space:]]+=/ {print $2, $4}'

measure() {
    local mode="$1" run="$2" process_kib container_bytes anon_bytes file_bytes app_output memory_stat
    local flags=(-Xshare:auto)
    if [ "$mode" = aot ]; then flags+=(-Dspring.aot.enabled=true); fi

    CONTAINER_ID="$(docker run -d --rm --memory=1g --memory-swap=1g --network=none \
        --mount "type=bind,source=$JAR,target=/app/application.jar,readonly" \
        -w /app eclipse-temurin:25-jre \
        java "${HEAP_FLAGS[@]}" "${flags[@]}" -jar application.jar)"

    for _ in $(seq 1 600); do
        app_output="$(docker logs "$CONTAINER_ID" 2>&1)"
        if [[ "$app_output" == *ApplicationReadyEvent* ]]; then break; fi
        sleep 0.1
    done
    [[ "$app_output" == *ApplicationReadyEvent* ]]
    if [ "$mode" = aot ]; then
        [[ "$app_output" == *'Starting AOT-processed StartupApplication'* ]]
    fi
    sleep 0.5
    process_kib="$(docker exec "$CONTAINER_ID" awk '/^VmRSS:/ {print $2}' /proc/1/status)"
    container_bytes="$(docker exec "$CONTAINER_ID" cat /sys/fs/cgroup/memory.current)"
    memory_stat="$(docker exec "$CONTAINER_ID" cat /sys/fs/cgroup/memory.stat)"
    anon_bytes="$(printf '%s\n' "$memory_stat" | awk '$1 == "anon" {print $2}')"
    file_bytes="$(printf '%s\n' "$memory_stat" | awk '$1 == "file" {print $2}')"
    test "$(docker exec "$CONTAINER_ID" cat /sys/fs/cgroup/memory.max)" = 1073741824

    if [ "$run" != discard ]; then
        printf '%s\t%s\t%s\t%s\t%s\t%s\n' "$mode" "$run" "$process_kib" "$container_bytes" "$anon_bytes" "$file_bytes" >>"$METRICS"
        log "$mode $run/$MEMORY_REPEAT: process=${process_kib} KiB, container=${container_bytes} B, anon=${anon_bytes} B, file=${file_bytes} B"
    fi
    docker rm -f "$CONTAINER_ID" >/dev/null
    CONTAINER_ID=""
}

log "조건별 첫 실행은 제외하고 Ready 로그 0.5초 뒤 메모리 측정"
for mode in normal aot; do measure "$mode" discard; done
for run in $(seq 1 "$MEMORY_REPEAT"); do
    if ((run % 2 == 1)); then modes=(normal aot); else modes=(aot normal); fi
    for mode in "${modes[@]}"; do measure "$mode" "$run"; done
done

log "Ready 직후 프로세스 메모리 (MiB)"
awk 'NR > 1 {printf "%s\t%.3f\n", $1, $3 / 1024}' "$METRICS" | summarize /dev/stdin
log "Ready 직후 컨테이너 전체 메모리 (MiB)"
awk 'NR > 1 {printf "%s\t%.3f\n", $1, $4 / 1048576}' "$METRICS" | summarize /dev/stdin
log "Ready 직후 프로세스 할당 영역 (MiB)"
awk 'NR > 1 {printf "%s\t%.3f\n", $1, $5 / 1048576}' "$METRICS" | summarize /dev/stdin
log "Ready 직후 파일 캐시 (MiB)"
awk 'NR > 1 {printf "%s\t%.3f\n", $1, $6 / 1048576}' "$METRICS" | summarize /dev/stdin
