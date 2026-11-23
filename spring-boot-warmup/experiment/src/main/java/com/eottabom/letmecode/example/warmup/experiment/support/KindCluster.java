package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Rolling Update 실험용 kind 클러스터. 클러스터가 없으면 만들고, 앱 이미지를 빌드해서 넣고, 매니페스트를 적용한다. 다른 클러스터는 건드리지
 * 않도록 모든 kubectl 명령에 이 클러스터의 context 를 붙인다.
 */
public final class KindCluster {

	/**
	 * 클러스터 이름. 다른 실험의 클러스터와 겹치지 않게 따로 둔다.
	 */
	public static final String NAME = "warmup-lab";

	/**
	 * 실험 대상 Deployment.
	 */
	public static final String DEPLOYMENT = "deployment/warmup-app";

	private static final String APP_IMAGE = "warmup-app:local";

	private KindCluster() {
	}

	/**
	 * 클러스터와 MySQL, Redis, 스텁 서버를 준비하고 앱 이미지를 넣는다. 앱 Deployment 는 실험마다 따로 적용한다.
	 * @param report 진행 로그를 남길 곳
	 */
	public static void prepare(Report report) {
		Path moduleDir = ExperimentEnvironment.moduleDir();
		if (!Command.run("kind", "get", "clusters").lines().toList().contains(NAME)) {
			report.log("kind 클러스터 " + NAME + " 생성");
			Command.run("kind", "create", "cluster", "--name", NAME, "--config",
					moduleDir.resolve("k8s/kind.yaml").toString());
		}
		report.log("앱 이미지 빌드 후 클러스터에 넣기");
		Command.run("docker", "build", "-q", "-t", APP_IMAGE, moduleDir.resolve("app").toString());
		for (String image : List.of(APP_IMAGE, "mysql:8.4", "redis:7.4", "nginx:1.25-alpine")) {
			load(image);
		}
		kubectl("apply", "-f", moduleDir.resolve("k8s/dependencies.yaml").toString());
		kubectl("rollout", "status", "deployment/mysql", "--timeout=300s");
		kubectl("rollout", "status", "deployment/redis", "--timeout=300s");
		kubectl("rollout", "status", "deployment/stub", "--timeout=300s");
		report.print("Kubernetes: " + kubectl("version", "-o", "json").lines()
			.filter((line) -> line.contains("gitVersion"))
			.skip(1)
			.findFirst()
			.orElse("?")
			.trim());
	}

	// Docker Desktop 이 여러 플랫폼용으로 받아 둔 이미지는 kind load docker-image 가 실패해서,
	// Docker 서버와 같은 플랫폼만 파일로 저장한 뒤 넣는다.
	private static void load(String image) {
		String platform = "linux/" + Command.run("docker", "version", "--format", "{{.Server.Arch}}").trim();
		Path archive = ExperimentEnvironment.outputDir().resolve("kind-image.tar");
		try {
			Command.run("docker", "save", "--platform", platform, "-o", archive.toString(), image);
			Command.run("kind", "load", "image-archive", archive.toString(), "--name", NAME);
			Files.deleteIfExists(archive);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * 매니페스트를 적용한다.
	 * @param file 모듈 폴더 기준 파일 경로 (예: k8s/app.yaml)
	 */
	public static void apply(String file) {
		kubectl("apply", "-f", ExperimentEnvironment.moduleDir().resolve(file).toString());
	}

	/**
	 * Deployment 가 있으면 Pod 수를 바꾼다. 다른 실험의 Pod 가 CPU 를 나눠 쓰지 않게 0 으로 줄일 때 쓴다.
	 * @param deployment 이름 (예: warmup-blue)
	 * @param replicas 바꿀 개수
	 */
	public static void scaleIfExists(String deployment, int replicas) {
		if (!kubectl("get", "deployments", "-o", "name").contains("deployment.apps/" + deployment + "\n")) {
			return;
		}
		kubectl("scale", "deployment/" + deployment, "--replicas=" + replicas);
	}

	/**
	 * 이 클러스터에 kubectl 을 실행한다.
	 * @param args kubectl 인자
	 * @return 출력
	 */
	public static String kubectl(String... args) {
		List<String> command = new ArrayList<>(List.of("kubectl", "--context", "kind-" + NAME));
		command.addAll(List.of(args));
		return Command.run(command.toArray(String[]::new));
	}

	/**
	 * Deployment 의 Warm-up 반복 횟수와 CPU 를 바꾼다. Pod 가 떠 있으면 바뀐 설정으로 Rolling Update 가 시작된다.
	 * @param deployment 대상 (예: deployment/warmup-app)
	 * @param warmupIterations 반복 횟수
	 * @param cpu requests 와 limits 에 같이 넣을 CPU 값 (예: 1, 500m)
	 */
	public static void configure(String deployment, int warmupIterations, String cpu) {
		kubectl("set", "env", deployment, "WARMUP_ITERATIONS=" + warmupIterations);
		kubectl("set", "resources", deployment, "--requests=cpu=" + cpu, "--limits=cpu=" + cpu);
	}

	/**
	 * 종료 중인 이전 Pod 까지 사라져서 Pod 수가 replicas 와 같아질 때까지 기다린다.
	 * @param label 고를 레이블 (예: app=warmup-app)
	 * @param count 기다릴 개수
	 */
	public static void waitForPodCount(String label, int count) {
		for (int i = 0; i < 120; i++) {
			if (podNames(label).size() == count) {
				return;
			}
			Sleep.millis(1000);
		}
		throw new IllegalStateException("Pod 수가 " + count + " 개가 되지 않았다");
	}

	/**
	 * 가장 최근에 만든 ReplicaSet 의 Pod 이름 목록. Rolling Update 직후 종료 중인 이전 Pod 를 빼려고 쓴다.
	 * @param label 고를 레이블 (예: app=warmup-app)
	 * @return 이름 목록 (pod/이름 형식)
	 */
	public static List<String> newestPodNames(String label) {
		List<String> replicaSets = kubectl("get", "replicasets", "-l", label, "--sort-by=.metadata.creationTimestamp",
				"-o", "jsonpath={range .items[*]}{.metadata.labels.pod-template-hash}{\"\\n\"}{end}")
			.lines()
			.filter((line) -> !line.isBlank())
			.toList();
		return podNames(label + ",pod-template-hash=" + replicaSets.getLast());
	}

	/**
	 * 앱 Pod 이름 목록.
	 * @param label 고를 레이블 (예: color=green)
	 * @return 이름 목록 (pod/이름 형식)
	 */
	public static List<String> podNames(String label) {
		return kubectl("get", "pods", "-l", label, "-o", "name").lines().filter((line) -> !line.isBlank()).toList();
	}

}
