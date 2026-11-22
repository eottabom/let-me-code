package com.eottabom.letmecode.example.jit.experiment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.eottabom.letmecode.example.jit.experiment.support.ChildJvm;
import com.eottabom.letmecode.example.jit.experiment.support.CompileLog;
import com.eottabom.letmecode.example.jit.experiment.support.Report;
import com.eottabom.letmecode.example.jit.target.Modes;

/**
 * 실험 7. 기본 설정에서 totalArea 메서드 전체의 Tier 4 컴파일이 판정 식보다 늦게 시작되는 이유를 본다.
 * <p>
 * modes 실험의 {@code log} 모드 프로그램을 {@code -XX:+PrintTieredEvents} 와 함께 {@code repeat} 번
 * 실행한다. 이 플래그는 컴파일 정책이 런타임 알림을 받을 때마다(call, loop) 그때의 단계, 카운터, 대기열 상태를 한 줄씩 찍고, 컴파일을 요청할
 * 때 compile 줄을 찍는다. 각 줄 앞의 가장 가까운 {@code [mark] calls=N} 을 그 줄의 호출 수(100 번 단위)로 읽는다.
 * <p>
 * 보는 것은 아래와 같다.
 * <ul>
 * <li>루프의 OSR Tier 4 컴파일을 처음 요청한 호출</li>
 * <li>Tier 3 코드의 call 알림 가운데, 이미 요청한 컴파일이 끝나지 않아(status=in-queue) 새 컴파일을 요청하지 않은 알림의 호출과
 * 그때의 Tier 3 이후 호출 수. in-queue 는 메서드의 queued_for_compilation 플래그라, 대기열에서 기다리는 중인지 컴파일하는
 * 중인지는 구분하지 않는다</li>
 * <li>메서드 전체의 Tier 4 컴파일을 처음 요청한 호출</li>
 * </ul>
 */
final class TieredEventsExperiment {

	private static final String METHOD = "Modes.totalArea";

	private static final Pattern MARK = Pattern.compile("^\\[mark] calls=(\\d+)$");

	private static final Pattern COMPILE = Pattern.compile("\\[compile level=(\\d) \\[[^]]*] @(-?\\d+)");

	private static final Pattern CALL_IN_QUEUE = Pattern
		.compile("\\[call level=3 \\[[^]]*] @-1 .* mdo=(\\d+)\\(\\d+\\),(\\d+)\\(\\d+\\).* status=in-queue");

	private TieredEventsExperiment() {
	}

	static void run() {
		Report report = new Report("tiered-events");
		int repeat = Report.repeat();
		List<String> options = List.of("-XX:+PrintTieredEvents", CompileLog.LOG_OPTION);
		Map<String, List<Double>> results = new LinkedHashMap<>();
		List<String> skippedLines = new ArrayList<>();
		for (int i = 0; i < repeat; i++) {
			report.print("실행 " + (i + 1) + "/" + repeat);
			String output = ChildJvm.run(options, Modes.class, "log");
			if (i == 0) {
				report.saveRaw("totalArea", output);
			}
			Run run = parse(output);
			add(results, "OSR Tier 4 요청", run.osrTier4);
			add(results, "메서드 Tier 4 요청", run.methodTier4);
			add(results, "요청이 끝나지 않아 건너뛴 판정 수", run.skipped.size());
			skippedLines.add("실행 " + (i + 1) + ": " + String.join(", ", run.skipped));
		}
		report.title("totalArea 의 Tier 4 요청 시점 (바로 앞 표시 값, 100 번 단위. " + repeat + "번 실행의 중앙값 [최소 ~ 최대], -1 은 없음)");
		results.forEach((name, values) -> report
			.print(String.format("%-24s  %s", name, TierTransitionExperiment.summary(values))));
		report.title(
				"OSR 요청 뒤 메서드 Tier 4 요청 전까지, 요청한 컴파일이 끝나지 않아(in-queue) 건너뛴 call 판정 (호출 수 / 그때 Tier 3 이후 호출 수, 루프 반복 수)");
		skippedLines.forEach(report::print);
	}

	private static void add(Map<String, List<Double>> results, String name, long value) {
		results.computeIfAbsent(name, (k) -> new ArrayList<>()).add((double) value);
	}

	static Run parse(String output) {
		long mark = 0;
		long osrTier4 = -1;
		long methodTier4 = -1;
		List<String> skipped = new ArrayList<>();
		for (String line : output.split("\n")) {
			Matcher markMatcher = MARK.matcher(line);
			if (markMatcher.matches()) {
				mark = Long.parseLong(markMatcher.group(1));
				continue;
			}
			if (!line.contains(METHOD) || methodTier4 >= 0) {
				continue;
			}
			Matcher compile = COMPILE.matcher(line);
			if (compile.find() && "4".equals(compile.group(1))) {
				if ("-1".equals(compile.group(2))) {
					methodTier4 = mark;
				}
				else if (osrTier4 < 0) {
					osrTier4 = mark;
				}
				continue;
			}
			Matcher call = CALL_IN_QUEUE.matcher(line);
			if (osrTier4 >= 0 && call.find()) {
				skipped.add(mark + " (" + call.group(1) + "번, " + call.group(2) + "번)");
			}
		}
		return new Run(osrTier4, methodTier4, skipped);
	}

	record Run(long osrTier4, long methodTier4, List<String> skipped) {
	}

}
