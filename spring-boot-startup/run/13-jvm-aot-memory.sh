#!/usr/bin/env bash
# 같은 추출본에서 Ready 직후 프로세스 RSS 를 세 JVM 실행 방식으로 비교한다.
source "$(dirname "$0")/lib.sh"

MEMORY_REPEAT="${MEMORY_REPEAT:-10}"
METRICS="$OUT_DIR/13-jvm-aot-memory.metrics.tsv"
WORK_DIR="$(mktemp -d "$OUT_DIR/aot-memory.XXXXXX")"
EXTRACTED="$WORK_DIR/application"
APP_JAR="$(basename "$JAR")"
printf 'mode\trun\trss_kib\n' >"$METRICS"
exec > >(tee "$OUT_DIR/13-jvm-aot-memory.txt") 2>&1

log "JDK: $("$JAVA_BIN" -version 2>&1 | sed -n 1p)"
log "JAR SHA-256: $(shasum -a 256 "$JAR" | awk '{print $1}')"
"$JAVA_BIN" -Djarmode=tools -jar "$JAR" extract --destination "$EXTRACTED"

(cd "$EXTRACTED" && "$JAVA_BIN" -XX:ArchiveClassesAtExit=application.jsa \
    -Dspring.context.exit=onRefresh -jar "$APP_JAR") \
    >"$OUT_DIR/13-jvm-aot-memory.cds-training.txt" 2>&1
(cd "$EXTRACTED" && "$JAVA_BIN" -XX:AOTCacheOutput=application.aot \
    -Dspring.context.exit=onRefresh -jar "$APP_JAR") \
    >"$OUT_DIR/13-jvm-aot-memory.training.txt" 2>&1
test -s "$EXTRACTED/application.jsa"
test -s "$EXTRACTED/application.aot"

(cd "$EXTRACTED" && "$JAVA_BIN" -Xshare:on -XX:SharedArchiveFile=application.jsa \
    -Xlog:cds=info -Dspring.context.exit=onRefresh -jar "$APP_JAR") \
    >"$OUT_DIR/13-jvm-aot-memory.cds-check.txt" 2>&1
grep -q 'Opened shared archive file application.jsa' "$OUT_DIR/13-jvm-aot-memory.cds-check.txt"
if grep -q 'Unable to use shared archive' "$OUT_DIR/13-jvm-aot-memory.cds-check.txt"; then
    echo "AppCDS 아카이브를 사용할 수 없다" >&2
    exit 1
fi
(cd "$EXTRACTED" && "$JAVA_BIN" -XX:AOTCache=application.aot -XX:AOTMode=on \
    -Xlog:aot=info -Dspring.context.exit=onRefresh -jar "$APP_JAR") \
    >"$OUT_DIR/13-jvm-aot-memory.cache-check.txt" 2>&1
grep -q 'Using AOT-linked classes: true' "$OUT_DIR/13-jvm-aot-memory.cache-check.txt"

measure() {
    local mode="$1" run="$2" flags=() rss_kib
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

    APP_LOG="$OUT_DIR/13-jvm-aot-memory-$run-$mode.app.txt"
    (cd "$EXTRACTED" && exec "$JAVA_BIN" "${flags[@]}" -jar "$APP_JAR") >"$APP_LOG" 2>&1 &
    APP_PID=$!
    wait_ready_log
    sleep 0.5
    rss_kib="$(ps -o rss= -p "$APP_PID" | tr -d ' ')"
    if ! [[ "$rss_kib" =~ ^[0-9]+$ ]]; then
        echo "$mode RSS 를 읽지 못했다" >&2
        return 1
    fi
    if [ "$run" != discard ]; then
        printf '%s\t%s\t%s\n' "$mode" "$run" "$rss_kib" >>"$METRICS"
        log "$mode $run/$MEMORY_REPEAT: ${rss_kib} KiB"
    fi
    stop_app
}

log "조건별 첫 실행은 제외하고, Ready 로그 확인 0.5초 뒤 RSS 측정"
for mode in default appcds aotcache; do
    measure "$mode" discard
done

for run in $(seq 1 "$MEMORY_REPEAT"); do
    case "$((run % 3))" in
        1) modes=(default appcds aotcache) ;;
        2) modes=(appcds aotcache default) ;;
        0) modes=(aotcache default appcds) ;;
    esac
    for mode in "${modes[@]}"; do
        measure "$mode" "$run"
    done
done

log "Ready 직후 RSS 요약 (MiB)"
awk 'NR > 1 { printf "%s RSS (MiB)\t%.3f\n", $1, $3 / 1024 }' "$METRICS" | summarize /dev/stdin
