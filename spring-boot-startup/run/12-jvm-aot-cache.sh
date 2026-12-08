#!/usr/bin/env bash
# 같은 추출본으로 기본 CDS, AppCDS, JVM AOT 캐시의 시작과 요청 시간을 비교한다.
source "$(dirname "$0")/lib.sh"

AOT_CACHE_REPEAT="${AOT_CACHE_REPEAT:-10}"
METRICS="$OUT_DIR/12-jvm-aot-cache.metrics.tsv"
WORK_DIR="$(mktemp -d "$OUT_DIR/aot-cache.XXXXXX")"
EXTRACTED="$WORK_DIR/application"
APP_JAR="$(basename "$JAR")"
printf '' >"$METRICS"
exec > >(tee "$OUT_DIR/12-jvm-aot-cache.txt") 2>&1
trap 'if [ -n "${APP_PID:-}" ]; then kill "$APP_PID" 2>/dev/null || true; fi' EXIT

log "JDK: $("$JAVA_BIN" -version 2>&1 | sed -n 1p)"
log "앱 빌드와 실행 JAR 추출"
(cd "$DEMO_DIR/.." && ./gradlew -q :spring-boot-startup:app:bootJar)
"$JAVA_BIN" -Djarmode=tools -jar "$JAR" extract --destination "$EXTRACTED"

log "AppCDS 아카이브 생성"
(cd "$EXTRACTED" && "$JAVA_BIN" -XX:ArchiveClassesAtExit=application.jsa \
    -Dspring.context.exit=onRefresh -jar "$APP_JAR") \
    >"$OUT_DIR/12-jvm-aot-cache.cds-training.txt" 2>&1
test -s "$EXTRACTED/application.jsa"

log "JVM AOT 캐시 생성"
(cd "$EXTRACTED" && "$JAVA_BIN" -XX:AOTCacheOutput=application.aot \
    -Dspring.context.exit=onRefresh -jar "$APP_JAR") \
    >"$OUT_DIR/12-jvm-aot-cache.training.txt" 2>&1
test -s "$EXTRACTED/application.aot"
log "파일 크기: AppCDS $(wc -c <"$EXTRACTED/application.jsa" | tr -d ' ')바이트, JVM AOT 캐시 $(wc -c <"$EXTRACTED/application.aot" | tr -d ' ')바이트"

# 두 파일이 생성됐다는 사실과 실제 사용 여부를 분리해 확인한다.
(cd "$EXTRACTED" && "$JAVA_BIN" -Xshare:on -XX:SharedArchiveFile=application.jsa \
    -Xlog:cds=info -Dspring.context.exit=onRefresh -jar "$APP_JAR") \
    >"$OUT_DIR/12-jvm-aot-cache.cds-check.txt" 2>&1
grep -q 'Opened shared archive file application.jsa' "$OUT_DIR/12-jvm-aot-cache.cds-check.txt"
if grep -q 'Unable to use shared archive' "$OUT_DIR/12-jvm-aot-cache.cds-check.txt"; then
    echo "AppCDS 아카이브를 사용할 수 없다" >&2
    exit 1
fi
(cd "$EXTRACTED" && "$JAVA_BIN" -XX:AOTCache=application.aot \
    -Xlog:aot=info -Dspring.context.exit=onRefresh -jar "$APP_JAR") \
    >"$OUT_DIR/12-jvm-aot-cache.cache-check.txt" 2>&1
grep -q 'Opened AOT cache application.aot' "$OUT_DIR/12-jvm-aot-cache.cache-check.txt"

start_mode() {
    local mode="$1" name="$2" flags=()
    if curl -s -o /dev/null --max-time 1 "$BASE_URL/actuator/health"; then
        echo "8080 포트에 이미 다른 앱이 떠 있다" >&2
        return 1
    fi
    case "$mode" in
        default) flags=(-Xshare:auto) ;;
        appcds) flags=(-Xshare:on -XX:SharedArchiveFile=application.jsa) ;;
        aotcache) flags=(-XX:AOTCache=application.aot) ;;
        *) echo "알 수 없는 모드: $mode" >&2; return 1 ;;
    esac
    APP_LOG="$OUT_DIR/$name.app.txt"
    (cd "$EXTRACTED" && exec "$JAVA_BIN" "${flags[@]}" -jar "$APP_JAR") >"$APP_LOG" 2>&1 &
    APP_PID=$!
}

measure() {
    local mode="$1" label="$2"
    start_mode "$mode" "12-jvm-aot-cache-$label-$mode"
    wait_ready
    sleep 0.5
    call_repeatedly /hello 200 >"$OUT_DIR/12-jvm-aot-cache-curl.txt"
    if [ "$(grep -c '^\[request\].*path=/hello status=200 ' "$APP_LOG")" -ne 200 ]; then
        echo "$mode 의 /hello 성공 요청이 200건이 아니다" >&2
        exit 1
    fi
    if [ "$label" != discard ]; then
        started_metrics | sed "s/^/$mode /" >>"$METRICS"
        sed -nE "s/^\[timeline\] \+ *([0-9]+)ms .*ApplicationReadyEvent$/$mode Ready (JVM 포함)\t\1/p" "$APP_LOG" >>"$METRICS"
        python3 "$DEMO_DIR/run/analyze.py" requests "$mode /hello" "$APP_LOG" \
            "$OUT_DIR/12-jvm-aot-cache-curl.txt" >>"$METRICS"
    fi
    stop_app
}

log "각 모드의 첫 실행 결과는 집계에서 제외"
for mode in default appcds aotcache; do
    measure "$mode" discard
done

for run in $(seq 1 "$AOT_CACHE_REPEAT"); do
    case "$((run % 3))" in
        1) modes=(default appcds aotcache) ;;
        2) modes=(appcds aotcache default) ;;
        0) modes=(aotcache default appcds) ;;
    esac
    for mode in "${modes[@]}"; do
        log "$mode 실행 $run/$AOT_CACHE_REPEAT"
        measure "$mode" "$run"
    done
done

log "모드별 $AOT_CACHE_REPEAT 번 요약 (ms)"
summarize "$METRICS"
