package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 실험할 Spring Boot 앱을 별도 JVM 프로세스로 띄우고 끈다. 앱 출력은 결과 폴더의 로그 파일로 받는다.
 */
public final class AppProcess implements AutoCloseable {

	/**
	 * 앱 주소. 실험은 한 번에 앱 하나만 띄우므로 고정 포트를 쓴다.
	 */
	public static final String BASE_URL = "http://localhost:8080";

	private static final HttpClient PROBE_CLIENT = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(1))
		.version(HttpClient.Version.HTTP_1_1)
		.build();

	private final Process process;

	private final Path logFile;

	private AppProcess(Process process, Path logFile) {
		this.process = process;
		this.logFile = logFile;
	}

	/**
	 * 앱을 띄운다.
	 * @param name 앱 로그 파일 이름
	 * @param env 앱에 넘길 환경 변수 (DB, Redis, 스텁 주소는 자동으로 넣는다)
	 * @param jvmOptions 앱 JVM 옵션
	 * @return 띄운 앱
	 */
	public static AppProcess start(String name, Map<String, String> env, List<String> jvmOptions) {
		// 이전 실행이 남아 포트를 잡고 있으면 그 앱이 대신 응답하므로 바로 멈춘다.
		if (statusCode("/actuator/health") > 0) {
			throw new IllegalStateException("8080 포트에 이미 다른 앱이 떠 있다");
		}
		ExperimentEnvironment environment = ExperimentEnvironment.get();
		List<String> command = new ArrayList<>();
		command.add(ExperimentEnvironment.javaHome().resolve("bin/java").toString());
		command.addAll(jvmOptions);
		command.add("-jar");
		command.add(ExperimentEnvironment.appJar().toString());
		Path logFile = ExperimentEnvironment.outputDir().resolve(name + ".app.txt");
		ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(logFile.toFile());
		builder.environment().put("DB_HOST", environment.dbHost());
		builder.environment().put("DB_PORT", String.valueOf(environment.dbPort()));
		builder.environment().put("REDIS_HOST", environment.redisHost());
		builder.environment().put("REDIS_PORT", String.valueOf(environment.redisPort()));
		builder.environment().put("STUB_URL", environment.stubUrl());
		builder.environment().putAll(env);
		try {
			return new AppProcess(builder.start(), logFile);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * readiness 가 200 을 응답할 때까지 100ms 마다 확인한다.
	 */
	public void waitReady() {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
		while (System.nanoTime() < deadline) {
			if (!this.process.isAlive()) {
				throw new IllegalStateException("앱이 시작 중에 종료됐다. 로그: " + this.logFile);
			}
			if (statusCode("/actuator/health/readiness") == 200) {
				return;
			}
			Sleep.millis(100);
		}
		throw new IllegalStateException("readiness 가 120초 안에 200 이 되지 않았다");
	}

	public String log() {
		try {
			return Files.readString(this.logFile);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * 첫 실행의 앱 로그처럼 결과로 남길 로그를 개인 경로와 사용자 이름을 지운 뒤 복사한다.
	 * @param fileName 결과 폴더에 남길 파일 이름
	 */
	public void keepLog(String fileName) {
		Report.writeSanitized(ExperimentEnvironment.outputDir().resolve(fileName), log());
	}

	/**
	 * 기록하지 않는 실행을 한 번 해서 jar 와 JDK 파일을 디스크 캐시에 올려 둔다.
	 * @param report 진행 로그를 남길 곳
	 */
	public static void discardRun(Report report) {
		report.log("버리는 실행 1번");
		try (AppProcess app = start("discard", Map.of(), List.of())) {
			app.waitReady();
		}
	}

	@Override
	public void close() {
		this.process.destroy();
		try {
			if (!this.process.waitFor(30, TimeUnit.SECONDS)) {
				this.process.destroyForcibly().waitFor();
			}
			Files.deleteIfExists(this.logFile);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static int statusCode(String path) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(BASE_URL + path))
				.timeout(Duration.ofSeconds(2))
				.build();
			return PROBE_CLIENT.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
		}
		catch (IOException ex) {
			return -1;
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return -1;
		}
	}

}
