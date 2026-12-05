#!/usr/bin/env bash
# 기본 CDS, CDS 비활성화, 애플리케이션 클래스까지 담은 CDS 의 시작과 요청 시간을 비교한다.
source "$(dirname "$0")/lib.sh"

CDS_REPEAT="${CDS_REPEAT:-5}"
METRICS="$OUT_DIR/11-cds.metrics.tsv"
WORK_DIR="$(mktemp -d "$OUT_DIR/cds.XXXXXX")"
EXTRACTED="$WORK_DIR/application"
EXTRACTED_JAR="$EXTRACTED/$(basename "$JAR")"
ARCHIVE="$EXTRACTED/application.jsa"
printf '' >"$METRICS"
exec > >(tee "$OUT_DIR/11-cds.txt") 2>&1
trap 'if [ -n "${APP_PID:-}" ]; then kill "$APP_PID" 2>/dev/null || true; fi' EXIT

log "JDK: $("$JAVA_BIN" -version 2>&1 | sed -n 1p)"
log "앱 빌드와 실행 JAR 추출"
(cd "$DEMO_DIR/.." && ./gradlew -q :spring-boot-startup:app:bootJar)
"$JAVA_BIN" -Djarmode=tools -jar "$JAR" extract --destination "$EXTRACTED"

log "앱 클래스 CDS 아카이브 생성"
(cd "$EXTRACTED" && "$JAVA_BIN" -XX:ArchiveClassesAtExit=application.jsa \
    -Dspring.context.exit=onRefresh -jar "$(basename "$JAR")") >"$OUT_DIR/11-cds.training.txt" 2>&1
test -s "$ARCHIVE"
log "아카이브 크기: $(du -h "$ARCHIVE" | awk '{print $1}')"

# 아카이브를 실제로 열 수 있는지 별도로 확인한다. 성능 측정 실행에는 CDS 로그를 남기지 않는다.
(cd "$EXTRACTED" && "$JAVA_BIN" -Xshare:on -XX:SharedArchiveFile=application.jsa \
    -Xlog:cds=info -Dspring.context.exit=onRefresh -jar "$(basename "$JAR")") \
    >"$OUT_DIR/11-cds.archive-check.txt" 2>&1
grep -q 'Opened shared archive file application.jsa' "$OUT_DIR/11-cds.archive-check.txt"

start_cds() {
    local mode="$1" name="$2" flags=()
    if curl -s -o /dev/null --max-time 1 "$BASE_URL/actuator/health"; then
        echo "8080 포트에 이미 다른 앱이 떠 있다" >&2
        return 1
    fi
    case "$mode" in
        off) flags=(-Xshare:off) ;;
        default) flags=(-Xshare:auto) ;;
        app) flags=(-Xshare:on -XX:SharedArchiveFile=application.jsa) ;;
    esac
    APP_LOG="$OUT_DIR/$name.app.txt"
    (cd "$EXTRACTED" && exec "$JAVA_BIN" "${flags[@]}" -jar "$(basename "$JAR")") >"$APP_LOG" 2>&1 &
    APP_PID=$!
}

measure() {
    local mode="$1" label="$2"
    start_cds "$mode" "11-cds-$label-$mode"
    wait_ready
    sleep 0.5
    call_repeatedly /hello 200 >"$OUT_DIR/11-cds-curl.txt"
    if [ "$(grep -c '^\[request\].*path=/hello status=200 ' "$APP_LOG")" -ne 200 ]; then
        echo "$mode 의 /hello 성공 요청이 200건이 아니다" >&2
        exit 1
    fi
    if [ "$label" != discard ]; then
        started_metrics | sed "s/^/$mode /" >>"$METRICS"
        sed -nE "s/^\[timeline\] \+ *([0-9]+)ms .*ApplicationReadyEvent$/$mode Ready (JVM 포함)\t\1/p" "$APP_LOG" >>"$METRICS"
        python3 "$DEMO_DIR/run/analyze.py" requests "$mode /hello" "$APP_LOG" \
            "$OUT_DIR/11-cds-curl.txt" >>"$METRICS"
    fi
    stop_app
}

log "각 모드의 첫 실행은 버린다"
for mode in off default app; do
    measure "$mode" discard
done

for run in $(seq 1 "$CDS_REPEAT"); do
    case "$((run % 3))" in
        1) modes=(off default app) ;;
        2) modes=(default app off) ;;
        0) modes=(app off default) ;;
    esac
    for mode in "${modes[@]}"; do
        log "$mode 실행 $run/$CDS_REPEAT"
        measure "$mode" "$run"
    done
done

log "모드별 $CDS_REPEAT 번 요약 (ms)"
summarize "$METRICS"
