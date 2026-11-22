package com.eottabom.letmecode.example.jit.experiment;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.eottabom.letmecode.example.jit.experiment.support.ChildJvm;
import com.eottabom.letmecode.example.jit.experiment.support.CompileLog;
import com.eottabom.letmecode.example.jit.experiment.support.Report;
import com.eottabom.letmecode.example.jit.target.Deopt;

/**
 * 실험 5. Circle 만 받던 {@code area} 가 C2 로 컴파일된 뒤 Square 가 들어오면 어떻게 되는지, 컴파일 로그와
 * deoptimization 로그로 본다.
 * <p>
 * 같은 프로그램을 {@code -XX:+PrintInlining} 으로 한 번 더 실행해, C2 가 {@code shape.area()} 호출 자리에 무엇을
 * 합쳤는지와 그 근거가 된 타입 프로파일을 본다. 프로파일 횟수는 실행마다 조금씩 다르다.
 */
final class DeoptExperiment {

	private static final String PACKAGE = "com.eottabom.letmecode.example.jit.target.";

	private static final String PACKAGE_PATH = "com/eottabom/letmecode/example/jit/target/";

	private static final Pattern DEOPT = Pattern
		.compile("level=(\\d) \\S+Deopt\\.area\\S+ trap_bci=(\\d+) (\\S+) (\\S+)");

	private DeoptExperiment() {
	}

	static void run() {
		Report report = new Report("deopt");
		String output = ChildJvm.run(List.of(CompileLog.LOG_OPTION, "-Xlog:deoptimization=debug:stdout:none"),
				Deopt.class);
		report.saveRaw("area", output);
		report.title("Deopt::area 의 컴파일 로그와 표시 줄 (순서대로)");
		for (String line : output.lines().toList()) {
			if (line.startsWith("[mark]") || line.contains("Deopt::area ")) {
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

		String inlining = ChildJvm
			.run(List.of("-XX:+UnlockDiagnosticVMOptions", "-XX:+PrintInlining", CompileLog.LOG_OPTION), Deopt.class);
		report.saveRaw("area-inlining", inlining);
		report.title("C2 가 area 를 컴파일할 때 shape.area() 자리에 합친 메서드와 타입 프로파일 (PrintInlining, 순서대로)");
		for (String line : inlining.lines().toList()) {
			String trimmed = line.trim();
			if (trimmed.startsWith("[mark]") || (trimmed.startsWith("@ 1 ") && trimmed.contains("TypeProfile"))) {
				report.print(trimmed.replace(PACKAGE, "").replace(PACKAGE_PATH, "").replaceAll("\\s+", " "));
			}
		}
	}

}
