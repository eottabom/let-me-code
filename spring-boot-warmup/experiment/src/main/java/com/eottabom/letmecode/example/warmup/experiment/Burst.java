package com.eottabom.letmecode.example.warmup.experiment;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.eottabom.letmecode.example.warmup.experiment.support.AppLog;
import com.eottabom.letmecode.example.warmup.experiment.support.AppProcess;
import com.eottabom.letmecode.example.warmup.experiment.support.ExperimentEnvironment;
import com.eottabom.letmecode.example.warmup.experiment.support.JfrPhases;
import com.eottabom.letmecode.example.warmup.experiment.support.LoadTest;
import com.eottabom.letmecode.example.warmup.experiment.support.Report;
import com.eottabom.letmecode.example.warmup.experiment.support.Sleep;

/**
 * 효과 2 와 반복 횟수. Ready 뒤 3초 쉬었다가 k6 로 VU 4개가 /users/1 을 10초 동안 쉬지 않고 호출한다.
 * <p>
 * Warm-up 반복 횟수마다 Ready 까지 걸린 시간, 구간별 애플리케이션 CPU, 컴파일러 스레드 CPU, 컴파일 수, k6 처리량과 응답 시간을 잰다.
 * CPU 와 컴파일은 JFR 로 100ms 마다 기록한다. 초당 수천 건을 보내므로 요청마다 남기는 [request] 로그는 끈다.
 */
final class Burst {

	private static final List<Integer> DEFAULT_ITERATIONS = List.of(0, 1, 100, 1000);

	private Burst() {
	}

	static void run(String[] args) {
		List<Integer> iterationsList = (args.length > 0) ? Arrays.stream(args).map(Integer::valueOf).toList()
				: DEFAULT_ITERATIONS;
		Report report = new Report("burst");
		report.print("코어 수: " + Runtime.getRuntime().availableProcessors());
		int repeat = ExperimentEnvironment.repeat();
		AppProcess.discardRun(report);
		for (int iterations : iterationsList) {
			for (int run = 1; run <= repeat; run++) {
				report.log("warmup=" + iterations + " 실행 " + run + "/" + repeat);
				measure(report, iterations);
			}
		}
		report.summarize("실행 " + repeat + "번씩 요약 (CPU 는 코어 몇 개를 썼는지, 응답 시간은 ms)");
	}

	private static void measure(Report report, int iterations) {
		String prefix = "warmup=" + iterations + " ";
		Path jfrFile = ExperimentEnvironment.outputDir().resolve("burst.jfr");
		JfrPhases.delete(jfrFile);
		String jfrOption = "-XX:StartFlightRecording:filename=" + jfrFile + ",dumponexit=true,"
				+ "jdk.CPULoad#period=100ms,jdk.ThreadCPULoad#period=100ms,jdk.Compilation#threshold=0ms";
		String log;
		LoadTest.Result load;
		try (AppProcess app = AppProcess.start("burst",
				Map.of("WARMUP_ITERATIONS", String.valueOf(iterations), "LOG_REQUESTS", "false"), List.of(jfrOption))) {
			app.waitReady();
			Sleep.millis(3000);
			load = LoadTest.run();
			Sleep.millis(1000);
			log = app.log();
		}
		report.add(prefix + "Ready (JVM 시작 기준)", AppLog.timelineMillis(log, "ApplicationReadyEvent"));
		AppLog.warmupMillis(log).ifPresent((millis) -> report.add(prefix + "Warm-up 시간", millis));
		JfrPhases.analyze(jfrFile, log, load.startEpochSeconds())
			.forEach((name, value) -> report.add(prefix + name, value));
		for (LoadTest.Phase phase : load.phases()) {
			report.add(prefix + phase.name() + " 처리량 (초당 요청)", phase.throughput());
			report.add(prefix + phase.name() + " 평균 응답 시간", phase.avg());
			report.add(prefix + phase.name() + " p99 응답 시간", phase.p99());
			report.add(prefix + phase.name() + " 최대 응답 시간", phase.max());
		}
		JfrPhases.delete(jfrFile);
	}

}
