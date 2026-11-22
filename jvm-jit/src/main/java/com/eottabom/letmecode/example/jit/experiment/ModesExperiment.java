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
import com.eottabom.letmecode.example.jit.experiment.support.Stats;
import com.eottabom.letmecode.example.jit.target.Modes;

/**
 * 실험 6. 같은 작업을 2만 번 부르며 호출 구간마다 걸린 시간을, 실행 모드를 바꿔 비교한다. 조건마다 JVM 을 {@code repeat} 번 새로
 * 띄우고, 조건을 번갈아 실행해 시간이 흐르며 생기는 차이가 한 조건에 몰리지 않게 한다.
 * <p>
 * 이어서 같은 프로그램을 컴파일 로그와 함께 {@code log} 모드로 다시 {@code repeat} 번 실행해, totalArea 메서드 전체가 각
 * 단계로 처음 컴파일되기 시작한 호출(100 번 단위)과, 그 호출부터 200 번 연속 1,000ns 이하, 400ns 이하가 된 첫 호출을 본다.
 */
final class ModesExperiment {

	private static final Map<String, List<String>> CONDITIONS = new LinkedHashMap<>();

	private static final String[] BUCKETS = { "1", "2", "3~10", "11~100", "101~1000", "1001~5000", "5001~10000",
			"10001~20000" };

	private static final Pattern TIME = Pattern.compile("\\[time]((?: \\d+)+)");

	private static final Pattern FAST = Pattern.compile("\\[fast<=(\\d+)] (-?\\d+)");

	private static final int[] LEVELS = { 1, 3, 4 };

	static {
		CONDITIONS.put("인터프리터만 (-Xint)", List.of("-Xint"));
		CONDITIONS.put("C1 만 (TieredStopAtLevel=1)", List.of("-XX:TieredStopAtLevel=1"));
		CONDITIONS.put("C2 만 (-TieredCompilation)", List.of("-XX:-TieredCompilation"));
		CONDITIONS.put("기본 (Tiered)", List.of());
	}

	private ModesExperiment() {
	}

	static void run() {
		Report report = new Report("modes");
		int repeat = Report.repeat();
		Map<String, List<long[]>> runs = new LinkedHashMap<>();
		for (int i = 0; i < repeat; i++) {
			report.print("시간 측정 " + (i + 1) + "/" + repeat);
			for (Map.Entry<String, List<String>> condition : CONDITIONS.entrySet()) {
				runs.computeIfAbsent(condition.getKey(), (k) -> new ArrayList<>())
					.add(parse(ChildJvm.run(condition.getValue(), Modes.class)));
			}
		}
		report.title("호출 구간별 한 번 호출 시간 (ns). 구간 안의 중앙값을 " + repeat + "번 실행에서 다시 중앙값 [최소 ~ 최대]");
		report.print(String.format("%-28s  %s", "조건", String.join(" | ", BUCKETS)));
		runs.forEach((condition, values) -> {
			List<String> cells = new ArrayList<>();
			for (int b = 0; b < BUCKETS.length; b++) {
				int index = b;
				List<Double> bucket = values.stream().map((value) -> (double) value[index]).toList();
				cells
					.add(String.format("%.0f [%.0f~%.0f]", Stats.median(bucket), Stats.min(bucket), Stats.max(bucket)));
			}
			report.print(String.format("%-28s  %s", condition, String.join(" | ", cells)));
		});
		runLog(report, repeat);
	}

	private static void runLog(Report report, int repeat) {
		Map<String, Map<String, List<Double>>> results = new LinkedHashMap<>();
		for (int i = 0; i < repeat; i++) {
			report.print("컴파일 로그 " + (i + 1) + "/" + repeat);
			for (Map.Entry<String, List<String>> condition : CONDITIONS.entrySet()) {
				if (condition.getValue().contains("-Xint")) {
					continue;
				}
				List<String> options = new ArrayList<>(condition.getValue());
				options.add(CompileLog.LOG_OPTION);
				String output = ChildJvm.run(options, Modes.class, "log");
				Map<String, List<Double>> result = results.computeIfAbsent(condition.getKey(),
						(k) -> new LinkedHashMap<>());
				CompileLog log = new CompileLog(output);
				for (int level : LEVELS) {
					long mark = log.firstMark("Modes::totalArea", level, false);
					if (mark >= 0) {
						result.computeIfAbsent("Tier " + level + " 컴파일", (k) -> new ArrayList<>()).add((double) mark);
					}
				}
				Matcher matcher = FAST.matcher(output);
				while (matcher.find()) {
					result.computeIfAbsent(matcher.group(1) + "ns 이하", (k) -> new ArrayList<>())
						.add(Double.parseDouble(matcher.group(2)));
				}
			}
		}
		report.title("메서드 전체 컴파일이 시작된 호출(바로 앞 표시 값, 100 번 단위)과 200 번 연속 기준 이하가 된 첫 호출 (" + repeat
				+ "번 실행의 중앙값 [최소 ~ 최대], -1 은 없음)");
		results.forEach((condition, result) -> {
			List<String> cells = new ArrayList<>();
			result.forEach((name, values) -> cells.add(name + " " + TierTransitionExperiment.summary(values)));
			report.print(String.format("%-28s  %s", condition, String.join(" | ", cells)));
		});
	}

	private static long[] parse(String output) {
		Matcher matcher = TIME.matcher(output);
		if (!matcher.find()) {
			throw new IllegalStateException("시간 줄이 없다\n" + output);
		}
		return java.util.Arrays.stream(matcher.group(1).trim().split(" ")).mapToLong(Long::parseLong).toArray();
	}

}
