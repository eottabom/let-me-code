#!/usr/bin/env bash
# 일반 JVM 실행과 Spring AOT 실행에서 시작 시간과 요청 시간을 비교한다.
# 같은 JAR 을 쓰되 실행 속성만 바꿔 AOT 생성 코드의 사용 여부를 분리한다.
source "$(dirname "$0")/lib.sh"

# 준비 스크립트와 별도 셸에서 실행해도 외부 API 스텁이 살아 있도록 한다.
if ! curl -fsS --max-time 1 http://localhost:18090/stub.json >/dev/null 2>&1; then
	python3 -m http.server 18090 --bind 127.0.0.1 --directory "$DEMO_DIR/run/stub" >/dev/null 2>&1 &
	STUB_PID=$!
fi
trap 'if [ -n "${APP_PID:-}" ]; then kill "$APP_PID" 2>/dev/null || true; fi; if [ -n "${STUB_PID:-}" ]; then kill "$STUB_PID" 2>/dev/null || true; fi' EXIT

METRICS="$OUT_DIR/09-spring-aot.metrics.tsv"
printf '' >"$METRICS"

for path in /hello /users/1 /external; do
	for run in $(seq 1 "$REPEAT"); do
		# 한쪽 모드가 항상 먼저 실행되어 디스크 캐시 효과를 가져가지 않게 순서를 번갈아 둔다.
		if ((run % 2 == 1)); then
			modes=(normal aot)
		else
			modes=(aot normal)
		fi
		for mode in "${modes[@]}"; do
			log "$path $mode 실행 $run/$REPEAT"
			if [ "$mode" = aot ]; then
				start_app "09-spring-aot-$mode" -Dspring.aot.enabled=true
			else
				start_app "09-spring-aot-$mode"
			fi
			wait_ready
			if [ "$mode" = aot ]; then
				grep -q 'Starting AOT-processed StartupApplication' "$APP_LOG"
			fi
			sleep 0.5
			call_repeatedly "$path" 200 >"$OUT_DIR/09-spring-aot-curl.txt"
			if [ "$(grep -c "^\[request\].*path=$path status=200 " "$APP_LOG")" -ne 200 ]; then
				echo "$path 의 성공한 요청이 200건이 아니다" >&2
				exit 1
			fi
			started_metrics | sed "s/^/$mode /" >>"$METRICS"
			sed -nE "s/^\[timeline\] \+ *([0-9]+)ms .*ApplicationReadyEvent$/$mode Ready (JVM 포함)\t\1/p" "$APP_LOG" >>"$METRICS"
			python3 "$DEMO_DIR/run/analyze.py" requests "$mode $path" "$APP_LOG" \
				"$OUT_DIR/09-spring-aot-curl.txt" >>"$METRICS"
			stop_app
		done
	done
done

log "모드별 실행 $REPEAT 번 요약 (ms)"
summarize "$METRICS"
