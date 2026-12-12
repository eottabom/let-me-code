#!/usr/bin/env bash
# Spring AOT 전후 JVM Native Memory Tracking 의 Class 영역을 별도 실행에서 확인한다.
source "$(dirname "$0")/lib.sh"

NMT_REPEAT="${NMT_REPEAT:-3}"
HEAP_FLAGS=(-XX:InitialRAMPercentage=70 -XX:MaxRAMPercentage=70)
CONTAINER_ID=""
SUMMARY="$OUT_DIR/16-spring-aot-nmt.txt"

cleanup() {
    if [ -n "$CONTAINER_ID" ]; then docker rm -f "$CONTAINER_ID" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT

exec > >(tee "$SUMMARY") 2>&1
log "같은 JAR, 1 GiB 제한, 시작/최대 힙 70%, JDK 이미지에서 NMT summary 실행"
log "JAR SHA-256: $(shasum -a 256 "$JAR" | awk '{print $1}')"

measure() {
    local mode="$1" run="$2" app_output
    local flags=(-Xshare:auto -XX:NativeMemoryTracking=summary)
    if [ "$mode" = aot ]; then flags+=(-Dspring.aot.enabled=true); fi

    CONTAINER_ID="$(docker run -d --rm --memory=1g --memory-swap=1g --network=none \
        --mount "type=bind,source=$JAR,target=/app/application.jar,readonly" \
        -w /app eclipse-temurin:25-jdk \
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
    docker exec "$CONTAINER_ID" jcmd 1 VM.native_memory summary \
        >"$OUT_DIR/16-spring-aot-nmt-$mode-$run.txt"
    docker exec "$CONTAINER_ID" jcmd 1 GC.heap_info \
        >"$OUT_DIR/16-spring-aot-heap-$mode-$run.txt"
    log "$mode $run/$NMT_REPEAT: NMT summary, heap info 수집"
    docker rm -f "$CONTAINER_ID" >/dev/null
    CONTAINER_ID=""
}

for run in $(seq 1 "$NMT_REPEAT"); do
    if ((run % 2 == 1)); then modes=(normal aot); else modes=(aot normal); fi
    for mode in "${modes[@]}"; do measure "$mode" "$run"; done
done
