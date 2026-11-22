package com.eottabom.letmecode.example.jit.experiment;

import java.util.ArrayList;
import java.util.List;

import com.eottabom.letmecode.example.jit.experiment.support.ChildJvm;
import com.eottabom.letmecode.example.jit.experiment.support.CompileLog;
import com.eottabom.letmecode.example.jit.experiment.support.Report;
import com.eottabom.letmecode.example.jit.target.Osr;

/**
 * 실험 3. 한 번만 부르는 메서드 안의 루프가 몇 번째 반복 무렵 OSR 로 Tier 3, 4 컴파일되기 시작하는지 본다. JVM 을
 * {@code repeat} 번 새로 띄운다.
 */
final class OsrExperiment {

	private static final int[] LEVELS = { 3, 4 };

	private OsrExperiment() {
	}

	static void run() {
		Report report = new Report("osr");
		int repeat = Report.repeat();
		List<List<Double>> marks = List.of(new ArrayList<>(), new ArrayList<>());
		for (int i = 0; i < repeat; i++) {
			String output = ChildJvm.run(List.of(CompileLog.LOG_OPTION), Osr.class);
			if (i == 0) {
				report.saveRaw("totalSquareArea", output);
			}
			CompileLog log = new CompileLog(output);
			for (int j = 0; j < LEVELS.length; j++) {
				long mark = log.firstMark("Osr::totalSquareArea", LEVELS[j], true);
				if (mark >= 0) {
					marks.get(j).add((double) mark);
				}
			}
		}
		report.title("OSR 로 처음 컴파일되기 시작한 루프 반복 수 (" + repeat + "번 실행의 중앙값 [최소 ~ 최대])");
		report.print(String.format("%-16s  %26s  %26s", "메서드", "OSR Tier 3", "OSR Tier 4"));
		report.print(String.format("%-16s  %26s  %26s", "totalSquareArea",
				TierTransitionExperiment.summary(marks.get(0)), TierTransitionExperiment.summary(marks.get(1))));
	}

}
