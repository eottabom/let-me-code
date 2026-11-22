package com.eottabom.letmecode.example.jit.experiment;

import java.util.List;

import com.eottabom.letmecode.example.jit.experiment.support.ChildJvm;
import com.eottabom.letmecode.example.jit.experiment.support.Report;

/**
 * 실험 1. JIT 컴파일 전환과 inlining 에 쓰이는 플래그의 기본값을 {@code -XX:+PrintFlagsFinal} 로 확인한다. 이 값은 판정
 * 식에 들어가는 숫자일 뿐이고, 실제 전환 시점은 실험 2, 3 에서 따로 본다.
 */
final class FlagsExperiment {

	private static final List<String> FLAGS = List.of("TieredCompilation", "TieredStopAtLevel", "CICompilerCount",
			"Tier3InvocationThreshold", "Tier3MinInvocationThreshold", "Tier3CompileThreshold",
			"Tier3BackEdgeThreshold", "Tier4InvocationThreshold", "Tier4MinInvocationThreshold",
			"Tier4CompileThreshold", "Tier4BackEdgeThreshold", "Tier0InvokeNotifyFreqLog", "Tier3InvokeNotifyFreqLog",
			"Tier0BackedgeNotifyFreqLog", "Tier3BackedgeNotifyFreqLog", "C1MaxInlineSize", "MaxInlineSize",
			"FreqInlineSize");

	private FlagsExperiment() {
	}

	static void run() {
		Report report = new Report("flags");
		String output = ChildJvm.run(List.of("-XX:+PrintFlagsFinal", "-version"), FlagsExperiment.class);
		report.saveRaw("all", output);
		report.title("JIT 관련 플래그 기본값");
		for (String flag : FLAGS) {
			output.lines()
				.filter((line) -> line.matches("\\s*\\S+\\s+" + flag + "\\s+=.*"))
				.findFirst()
				.ifPresent((line) -> report
					.print(String.format("%-30s %s", flag, line.split("=")[1].trim().split("\\s+")[0])));
		}
	}

}
