package com.eottabom.letmecode.example.jit.experiment;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.eottabom.letmecode.example.jit.experiment.support.ChildJvm;
import com.eottabom.letmecode.example.jit.experiment.support.CompileLog;
import com.eottabom.letmecode.example.jit.experiment.support.Report;
import com.eottabom.letmecode.example.jit.target.Overview;

/**
 * 도입 예제. 한 번 부르는 loadConfig, 가끔 부르는 printStats, 계속 부르는 area 가 각각 어느 단계까지 컴파일되는지 보고, area
 * 에 Square 가 들어온 뒤 컴파일된 코드를 버리는지 본다.
 */
final class OverviewExperiment {

	private static final List<String> METHODS = List.of("Overview::loadConfig", "Overview::printStats",
			"Overview::area");

	private static final Pattern DEOPT = Pattern
		.compile("level=(\\d) \\S+Overview\\.area\\S+ trap_bci=(\\d+) (\\S+) (\\S+)");

	private OverviewExperiment() {
	}

	static void run() {
		Report report = new Report("overview");
		String output = ChildJvm.run(List.of(CompileLog.LOG_OPTION, "-Xlog:deoptimization=debug:stdout:none"),
				Overview.class);
		report.saveRaw("main", output);
		CompileLog log = new CompileLog(output);

		report.title("메서드별 컴파일 (시점은 500 번마다 찍은 표시 줄 기준)");
		for (String method : METHODS) {
			List<CompileLog.Event> events = log.events(method).stream().filter((event) -> !event.osr()).toList();
			if (events.isEmpty()) {
				report.print(method + ": 컴파일되지 않음 (인터프리터로만 실행)");
				continue;
			}
			for (CompileLog.Event event : events) {
				String when = (event.mark() == 0) ? "area 호출 500 번 전"
						: String.format("area 호출 %,d~%,d 번 사이", event.mark(), event.mark() + Overview.STEP);
				String note = event.note().isEmpty() ? "" : " (" + event.note() + ")";
				report.print(String.format("%s: Tier %d, %s%s", method, event.level(), when, note));
			}
		}

		report.title("Overview::area 의 컴파일 로그와 Square 시작 표시 (순서대로)");
		for (String line : output.lines().toList()) {
			if (line.startsWith("[mark] Square") || line.contains("Overview::area ")) {
				report.print(line.trim());
			}
		}
		report.title("deoptimization 로그 (같은 줄은 한 번만)");
		output.lines()
			.map(DEOPT::matcher)
			.filter(Matcher::find)
			.map((matcher) -> String.format("level=%s trap_bci=%s reason=%s action=%s", matcher.group(1),
					matcher.group(2), matcher.group(3), matcher.group(4)))
			.distinct()
			.forEach(report::print);
	}

}
