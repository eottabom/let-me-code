package com.eottabom.letmecode.example.jit.experiment;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.eottabom.letmecode.example.jit.experiment.support.ChildJvm;
import com.eottabom.letmecode.example.jit.experiment.support.CompileLog;
import com.eottabom.letmecode.example.jit.experiment.support.Report;
import com.eottabom.letmecode.example.jit.target.Inlining;

/**
 * 실험 4. {@code sumAreas} 를 컴파일할 때 크기가 다른 세 메서드를 합치는지 {@code -XX:+PrintInlining} 으로 본다.
 * <p>
 * C1(Tier 3) 은 {@code inline}, {@code callee is too large} 처럼, C2(Tier 4) 는
 * {@code inline (hot)}, {@code hot method too big} 처럼 찍는다. 같은 판정은 한 번만 적는다.
 */
final class InliningExperiment {

	private static final Pattern INLINE = Pattern
		.compile("@\\s+\\d+\\s+\\S+::(squareArea|triangleArea|manyShapesArea) \\((\\d+) bytes\\)\\s+(.+)$");

	private InliningExperiment() {
	}

	static void run() {
		Report report = new Report("inlining");
		String output = ChildJvm.run(
				List.of("-XX:+UnlockDiagnosticVMOptions", "-XX:+PrintInlining", CompileLog.LOG_OPTION), Inlining.class);
		report.saveRaw("sumAreas", output);
		report.title("sumAreas 를 컴파일할 때의 inlining 판정");
		report.print(String.format("%-15s  %8s  %s", "메서드", "크기", "판정"));
		Set<String> seen = new LinkedHashSet<>();
		for (String line : output.lines().toList()) {
			Matcher matcher = INLINE.matcher(line.trim());
			if (matcher.find()) {
				String row = String.format("%-15s  %5s 바이트  %s", matcher.group(1), matcher.group(2),
						matcher.group(3).trim());
				if (seen.add(row)) {
					report.print(row);
				}
			}
		}
	}

}
