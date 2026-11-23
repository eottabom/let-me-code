package com.eottabom.letmecode.example.warmup.experiment;

import java.util.Arrays;
import java.util.List;

import com.eottabom.letmecode.example.warmup.experiment.support.AppLog;
import com.eottabom.letmecode.example.warmup.experiment.support.DeployLoad;
import com.eottabom.letmecode.example.warmup.experiment.support.ExperimentEnvironment;
import com.eottabom.letmecode.example.warmup.experiment.support.KindCluster;
import com.eottabom.letmecode.example.warmup.experiment.support.Report;
import com.eottabom.letmecode.example.warmup.experiment.support.Sleep;

/**
 * 효과 3 과 CPU limit. kind 클러스터에서 초당 600건을 계속 보내면서 Rolling Update 를 하고, 배포 전과 배포 중의 응답 시간과
 * 오류율을 잰다.
 * <p>
 * 인자로 CPU 값을 주면 그 값마다(requests = limits) 같은 측정을 한다. 기본은 1코어 하나다.
 *
 * <pre>
 * ./gradlew :spring-boot-warmup:experiment:run --args='rolling-update'
 * ./gradlew :spring-boot-warmup:experiment:run --args='rolling-update 500m 1 2'
 * </pre>
 */
final class RollingUpdate {

	private static final List<Integer> WARMUP_ITERATIONS = List.of(0, 1, 1000);

	private static final String DEPLOYMENT = "deployment/warmup-app";

	private static final String LABEL = "app=warmup-app";

	// 부하를 시작하고 이만큼 지난 뒤 Rolling Update 를 시작한다. 그 전 구간이 배포 전 기준이 된다.
	private static final int ROLLOUT_AFTER_SECONDS = 15;

	// 이전 Pod 가 내려간 뒤에도 남는 영향을 보려고, 배포가 끝나고 이만큼 더 배포 중으로 센다.
	private static final int AFTER_ROLLOUT_SECONDS = 5;

	// 측정 전에 기존 Pod 에 먼저 부하를 주는 시간.
	private static final int PRELOAD_SECONDS = 30;

	private RollingUpdate() {
	}

	static void run(String[] args) {
		boolean cpuLimit = args.length > 0;
		List<String> cpus = cpuLimit ? Arrays.asList(args) : List.of("1");
		String name = cpuLimit ? "cpu-limit" : "rolling-update";
		Report report = new Report(name);
		report.print("부하: 초당 " + DeployLoad.RATE + "건, 부하 시작 " + ROLLOUT_AFTER_SECONDS + "초 뒤 Rolling Update");
		KindCluster.prepare(report);
		KindCluster.scaleIfExists("warmup-blue", 0);
		KindCluster.scaleIfExists("warmup-green", 0);
		KindCluster.apply("k8s/app.yaml");
		int repeat = ExperimentEnvironment.repeat();
		for (String cpu : cpus) {
			for (int iterations : WARMUP_ITERATIONS) {
				String condition = (cpuLimit ? "cpu=" + cpu + " " : "") + "warmup=" + iterations;
				report.log(condition + " 으로 설정");
				KindCluster.configure(DEPLOYMENT, iterations, cpu);
				KindCluster.kubectl("rollout", "status", DEPLOYMENT, "--timeout=600s");
				KindCluster.waitForPodCount(LABEL, 2);
				for (int run = 1; run <= repeat; run++) {
					report.log(condition + " Rolling Update " + run + "/" + repeat);
					String timeline = (run == 1) ? name + "." + condition.replace(' ', '.') + ".first.timeline.tsv"
							: null;
					measure(report, condition + " ", timeline);
				}
			}
		}
		report.summarize("Rolling Update " + repeat + "번씩 요약 (응답 시간은 ms, 오류율은 %, 시간은 초)");
	}

	private static void measure(Report report, String prefix, String timelineFile) {
		double rolloutStart;
		double rolloutEnd;
		List<double[]> points;
		List<String> newPods;
		DeployLoad.preload("http://localhost:30080", PRELOAD_SECONDS);
		try (DeployLoad load = DeployLoad.start("http://localhost:30080")) {
			Sleep.millis(ROLLOUT_AFTER_SECONDS * 1000L);
			rolloutStart = load.elapsedSeconds();
			KindCluster.kubectl("rollout", "restart", DEPLOYMENT);
			KindCluster.kubectl("rollout", "status", DEPLOYMENT, "--timeout=600s");
			rolloutEnd = load.elapsedSeconds();
			newPods = KindCluster.newestPodNames(LABEL);
			points = load.finish();
		}
		KindCluster.waitForPodCount(LABEL, 2);
		// 첫 1초는 k6 가 VU 를 늘리는 구간이라 배포 전 기준에서 뺀다.
		DeployLoad.addWindow(report, prefix + "배포 전", points, 1, rolloutStart);
		DeployLoad.addWindow(report, prefix + "배포 중", points, rolloutStart, rolloutEnd + AFTER_ROLLOUT_SECONDS);
		report.add(prefix + "배포에 걸린 시간", rolloutEnd - rolloutStart);
		report.add(prefix + "전체 오류 건수", points.stream().filter((point) -> point[2] > 0).count());
		for (String pod : newPods) {
			String log = KindCluster.kubectl("logs", pod);
			report.add(prefix + "새 Pod Ready (JVM 시작 기준)",
					AppLog.timelineMillis(log, "ApplicationReadyEvent") / 1000.0);
			AppLog.warmupMillis(log).ifPresent((millis) -> report.add(prefix + "새 Pod Warm-up 시간", millis / 1000.0));
		}
		if (timelineFile != null) {
			DeployLoad.writeTimeline(timelineFile, points,
					(second) -> (second < rolloutStart) ? "배포 전" : (second < rolloutEnd) ? "배포 중" : "배포 후");
		}
	}

}
