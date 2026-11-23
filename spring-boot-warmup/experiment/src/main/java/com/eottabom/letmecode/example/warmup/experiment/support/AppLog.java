package com.eottabom.letmecode.example.warmup.experiment.support;

import java.util.List;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 앱 로그에서 실험에 쓰는 값을 뽑는다.
 */
public final class AppLog {

	private static final Pattern REQUEST = Pattern
		.compile("\\[request\\] seq=\\d+ uptime=\\d+ms path=(\\S+) status=\\d+ server=(\\d+)us$", Pattern.MULTILINE);

	private static final Pattern WARMUP = Pattern.compile("\\[warmup\\] .*, (\\d+)ms, 실패 (\\d+)건");

	private AppLog() {
	}

	/**
	 * RequestTimingFilter 가 남긴 경로별 서버 처리 시간(ms)을 요청 순서대로 돌려준다.
	 * @param log 앱 로그
	 * @param path 경로
	 * @return 서버 처리 시간 목록
	 */
	public static List<Double> serverMillis(String log, String path) {
		Matcher matcher = REQUEST.matcher(log);
		return matcher.results()
			.filter((result) -> result.group(1).equals(path))
			.map((result) -> Long.parseLong(result.group(2)) / 1000.0)
			.toList();
	}

	/**
	 * StartupTimeline 이 남긴 이벤트의 JVM 시작 기준 시간(ms).
	 * @param log 앱 로그
	 * @param event 이벤트 클래스 이름 (예: ApplicationReadyEvent)
	 * @return 시간
	 */
	public static long timelineMillis(String log, String event) {
		Matcher matcher = Pattern.compile("\\[timeline\\] \\+ *(\\d+)ms \\S+ +" + event + "$", Pattern.MULTILINE)
			.matcher(log);
		if (!matcher.find()) {
			throw new IllegalStateException(event + " 이 로그에 없다");
		}
		return Long.parseLong(matcher.group(1));
	}

	/**
	 * WarmupRunner 가 남긴 Warm-up 시간(ms). Warm-up 을 하지 않았으면 비어 있다.
	 * @param log 앱 로그
	 * @return 걸린 시간 (Warm-up 을 하지 않았으면 빈 값)
	 */
	public static OptionalLong warmupMillis(String log) {
		Matcher matcher = WARMUP.matcher(log);
		return matcher.find() ? OptionalLong.of(Long.parseLong(matcher.group(1))) : OptionalLong.empty();
	}

	/**
	 * WarmupRunner 가 남긴 Warm-up 실패 건수.
	 * @param log 앱 로그
	 * @return 실패 건수
	 */
	public static long warmupFailures(String log) {
		Matcher matcher = WARMUP.matcher(log);
		return matcher.find() ? Long.parseLong(matcher.group(2)) : 0;
	}

}
