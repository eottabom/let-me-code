package com.eottabom.letmecode.example.jit.experiment;

import java.util.ArrayList;
import java.util.List;

import com.eottabom.letmecode.example.jit.experiment.support.ChildJvm;
import com.eottabom.letmecode.example.jit.experiment.support.CompileLog;
import com.eottabom.letmecode.example.jit.experiment.support.Report;
import com.eottabom.letmecode.example.jit.experiment.support.Stats;
import com.eottabom.letmecode.example.jit.target.TierTransition;

/**
 * 실험 2. 성격이 다른 세 메서드가 몇 번째 호출 무렵 Tier 1, 3, 4 로 컴파일되기 시작하는지 본다. 메서드마다 JVM 을
 * {@code repeat} 번 새로 띄운다.
 * <p>
 * 표의 값은 컴파일 로그 줄 바로 앞에 찍힌 표시 줄의 호출 수다. 컴파일은 컴파일러 스레드에서 따로 일어나므로 100 번 단위로만 읽는다.
 */
final class TierTransitionExperiment {

	private static final List<String> METHODS = List.of("squareSides", "squareArea", "squareOrCircle");

	private static final int[] LEVELS = { 1, 3, 4 };

	private TierTransitionExperiment() {
	}

	static void run() {
		Report report = new Report("tier-transition");
		int repeat = Report.repeat();
		report.title("단계별로 처음 컴파일되기 시작한 호출 수 (" + repeat + "번 실행의 중앙값 [최소 ~ 최대], - 는 그 단계로 컴파일되지 않음)");
		report.print(String.format("%-15s  %22s  %22s  %22s", "메서드", "Tier 1", "Tier 3", "Tier 4"));
		for (String method : METHODS) {
			List<List<Double>> marks = new ArrayList<>();
			for (int level : LEVELS) {
				marks.add(new ArrayList<>());
			}
			for (int i = 0; i < repeat; i++) {
				String output = ChildJvm.run(List.of(CompileLog.LOG_OPTION), TierTransition.class, method);
				if (i == 0) {
					report.saveRaw(method, output);
				}
				CompileLog log = new CompileLog(output);
				for (int j = 0; j < LEVELS.length; j++) {
					long mark = log.firstMark("TierTransition::" + method, LEVELS[j], false);
					if (mark >= 0) {
						marks.get(j).add((double) mark);
					}
				}
			}
			report.print(String.format("%-15s  %22s  %22s  %22s", method, summary(marks.get(0)), summary(marks.get(1)),
					summary(marks.get(2))));
		}
	}

	static String summary(List<Double> values) {
		if (values.isEmpty()) {
			return "-";
		}
		return String.format("%.0f [%.0f ~ %.0f]", Stats.median(values), Stats.min(values), Stats.max(values));
	}

}
