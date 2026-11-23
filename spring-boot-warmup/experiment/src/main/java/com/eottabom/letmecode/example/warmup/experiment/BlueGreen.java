package com.eottabom.letmecode.example.warmup.experiment;

import java.util.List;

import com.eottabom.letmecode.example.warmup.experiment.support.AppLog;
import com.eottabom.letmecode.example.warmup.experiment.support.DeployLoad;
import com.eottabom.letmecode.example.warmup.experiment.support.ExperimentEnvironment;
import com.eottabom.letmecode.example.warmup.experiment.support.KindCluster;
import com.eottabom.letmecode.example.warmup.experiment.support.Report;
import com.eottabom.letmecode.example.warmup.experiment.support.Sleep;

/**
 * 효과 4. kind 클러스터에서 초당 600건을 계속 보내면서 Blue-Green 전환을 하고, 전환 전과 전환 직후의 응답 시간과 오류율을 잰다.
 * <p>
 * 새 쪽 Deployment 를 2개로 늘려 Ready 를 확인하고, 잠시 둔 뒤 Service 의 selector 를 새 쪽으로 바꾼다. 실행마다 blue
 * 와 green 이 번갈아 새 쪽이 된다.
 *
 * <pre>
 * ./gradlew :spring-boot-warmup:experiment:run --args='blue-green'
 * </pre>
 */
final class BlueGreen {

	private static final List<Integer> WARMUP_ITERATIONS = List.of(0, 1, 1000);

	private static final String CPU = "1";

	// 부하를 시작하고 이만큼 지난 뒤 새 쪽을 띄운다.
	private static final int START_AFTER_SECONDS = 15;

	// 새 쪽이 Ready 가 된 뒤 전환까지 기다리는 시간. 그 사이에 새 쪽은 요청을 받지 않는다.
	private static final int SWITCH_AFTER_READY_SECONDS = 5;

	// 전환 뒤 이만큼 지나고 이전 쪽을 내린다.
	private static final int OLD_DOWN_AFTER_SECONDS = 30;

	// 측정 전에 기존 쪽에 먼저 부하를 주는 시간.
	private static final int PRELOAD_SECONDS = 30;

	private static String active = "blue";

	private BlueGreen() {
	}

	static void run(String[] args) {
		Report report = new Report("blue-green");
		report.print("부하: 초당 " + DeployLoad.RATE + "건, 새 쪽 Ready 뒤 " + SWITCH_AFTER_READY_SECONDS + "초 지나 전환");
		KindCluster.prepare(report);
		KindCluster.scaleIfExists("warmup-app", 0);
		KindCluster.apply("k8s/bluegreen.yaml");
		// 처음에는 blue 가 트래픽을 받고 green 은 0개다.
		active = "blue";
		KindCluster.kubectl("patch", "service", "warmup-bg", "-p", selector(active));
		KindCluster.kubectl("scale", "deployment/warmup-green", "--replicas=0");
		KindCluster.kubectl("scale", "deployment/warmup-blue", "--replicas=2");
		KindCluster.kubectl("rollout", "status", "deployment/warmup-blue", "--timeout=600s");
		KindCluster.waitForPodCount("color=green", 0);
		int repeat = ExperimentEnvironment.repeat();
		for (int iterations : WARMUP_ITERATIONS) {
			for (int run = 1; run <= repeat; run++) {
				String condition = "warmup=" + iterations;
				report.log(condition + " Blue-Green 전환 " + run + "/" + repeat);
				String timeline = (run == 1) ? "blue-green." + condition + ".first.timeline.tsv" : null;
				measure(report, iterations, condition + " ", timeline);
			}
		}
		report.summarize("Blue-Green 전환 " + repeat + "번씩 요약 (응답 시간은 ms, 오류율은 %, 시간은 초)");
	}

	private static void measure(Report report, int iterations, String prefix, String timelineFile) {
		String next = active.equals("blue") ? "green" : "blue";
		String nextDeployment = "deployment/warmup-" + next;
		KindCluster.configure(nextDeployment, iterations, CPU);
		double switched;
		List<double[]> points;
		DeployLoad.preload("http://localhost:30081", PRELOAD_SECONDS);
		try (DeployLoad load = DeployLoad.start("http://localhost:30081")) {
			Sleep.millis(START_AFTER_SECONDS * 1000L);
			KindCluster.kubectl("scale", nextDeployment, "--replicas=2");
			KindCluster.kubectl("rollout", "status", nextDeployment, "--timeout=600s");
			Sleep.millis(SWITCH_AFTER_READY_SECONDS * 1000L);
			KindCluster.kubectl("patch", "service", "warmup-bg", "-p", selector(next));
			switched = load.elapsedSeconds();
			Sleep.millis(OLD_DOWN_AFTER_SECONDS * 1000L);
			KindCluster.kubectl("scale", "deployment/warmup-" + active, "--replicas=0");
			points = load.finish();
		}
		for (String pod : KindCluster.podNames("color=" + next)) {
			String log = KindCluster.kubectl("logs", pod);
			AppLog.warmupMillis(log).ifPresent((millis) -> report.add(prefix + "새 쪽 Warm-up 시간", millis / 1000.0));
		}
		KindCluster.waitForPodCount("color=" + active, 0);
		active = next;
		DeployLoad.addWindow(report, prefix + "전환 전", points, 1, switched);
		DeployLoad.addWindow(report, prefix + "전환 뒤 1초", points, switched, switched + 1);
		DeployLoad.addWindow(report, prefix + "전환 뒤 10초", points, switched, switched + 10);
		report.add(prefix + "전체 오류 건수", points.stream().filter((point) -> point[2] > 0).count());
		if (timelineFile != null) {
			DeployLoad.writeTimeline(timelineFile, points, (second) -> (second < switched) ? "전환 전" : "전환 뒤");
		}
	}

	private static String selector(String color) {
		return "{\"spec\":{\"selector\":{\"app\":\"warmup-bg\",\"color\":\"" + color + "\"}}}";
	}

}
