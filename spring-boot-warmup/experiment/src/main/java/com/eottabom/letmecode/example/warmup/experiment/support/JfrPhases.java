package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * JFR 기록에서 구간별 CPU 사용량과 JIT 컴파일 수를 낸다.
 * <ul>
 * <li>구간: 시작 중(JVM 시작부터 Started), Warm-up 중(Started 부터 Ready), Ready 후 대기, 요청 0~1초, 1~3초,
 * 3~10초</li>
 * <li>애플리케이션 CPU: jdk.CPULoad 의 jvmUser + jvmSystem 평균에 코어 수를 곱해 코어 몇 개를 썼는지로 바꾼다</li>
 * <li>컴파일러 스레드 CPU: jdk.ThreadCPULoad 중 C1, C2 CompilerThread 의 합을 같은 방식으로 바꾼다</li>
 * <li>컴파일 수: jdk.Compilation 의 compiler(c1, c2)별 개수</li>
 * </ul>
 */
public final class JfrPhases {

	private static final String EVENTS = "jdk.CPULoad,jdk.ThreadCPULoad,jdk.Compilation,jdk.JVMInformation";

	private JfrPhases() {
	}

	/**
	 * JFR 파일을 jfr print 로 JSON 으로 바꾼 뒤 구간별 값을 낸다.
	 * @param jfrFile 기록 파일
	 * @param appLog 앱 로그 (Started, Ready 시점)
	 * @param loadStartEpochSeconds 부하를 시작한 시각
	 * @return 지표 이름과 값
	 */
	public static Map<String, Double> analyze(Path jfrFile, String appLog, double loadStartEpochSeconds) {
		JsonNode events = print(jfrFile);
		int cores = Runtime.getRuntime().availableProcessors();
		double jvmStart = epochSeconds(find(events, "jdk.JVMInformation").get("values").get("jvmStartTime").asText());
		double started = AppLog.timelineMillis(appLog, "ApplicationStartedEvent") / 1000.0;
		double ready = AppLog.timelineMillis(appLog, "ApplicationReadyEvent") / 1000.0;
		double load = loadStartEpochSeconds - jvmStart;
		Map<String, double[]> phases = new LinkedHashMap<>();
		phases.put("시작 중", new double[] { 0, started });
		phases.put("Warm-up 중", new double[] { started, ready });
		phases.put("Ready 후 대기", new double[] { ready, load });
		phases.put("요청 0~1초", new double[] { load, load + 1 });
		phases.put("요청 1~3초", new double[] { load + 1, load + 3 });
		phases.put("요청 3~10초", new double[] { load + 3, load + 10 });

		Map<String, List<Double>> process = new HashMap<>();
		Map<Double, Double> threadSum = new TreeMap<>();
		Map<Double, Double> compilerSum = new HashMap<>();
		Map<String, Integer> compiles = new HashMap<>();
		for (JsonNode event : events) {
			JsonNode values = event.get("values");
			double at = epochSeconds(values.get("startTime").asText()) - jvmStart;
			String phase = phaseOf(phases, at);
			switch (event.get("type").asText()) {
				case "jdk.CPULoad" -> process.computeIfAbsent(phase, (key) -> new ArrayList<>())
					.add(values.get("jvmUser").asDouble() + values.get("jvmSystem").asDouble());
				case "jdk.ThreadCPULoad" -> {
					double bucket = Math.round(at * 10) / 10.0;
					double load100ms = values.get("user").asDouble() + values.get("system").asDouble();
					threadSum.merge(bucket, load100ms, Double::sum);
					if (values.get("eventThread").get("javaName").asText().contains("CompilerThread")) {
						compilerSum.merge(bucket, load100ms, Double::sum);
					}
				}
				case "jdk.Compilation" ->
					compiles.merge(phase + " " + values.get("compiler").asText(), 1, Integer::sum);
				default -> {
				}
			}
		}
		Map<String, List<Double>> compilerByPhase = new HashMap<>();
		threadSum.keySet()
			.forEach((bucket) -> compilerByPhase.computeIfAbsent(phaseOf(phases, bucket), (key) -> new ArrayList<>())
				.add(compilerSum.getOrDefault(bucket, 0.0)));

		Map<String, Double> result = new LinkedHashMap<>();
		for (String phase : phases.keySet()) {
			if (process.containsKey(phase)) {
				result.put(phase + " 애플리케이션 CPU (코어)", mean(process.get(phase)) * cores);
			}
			if (compilerByPhase.containsKey(phase)) {
				result.put(phase + " 컴파일러 스레드 CPU (코어)", mean(compilerByPhase.get(phase)) * cores);
			}
			result.put(phase + " C1 컴파일 수", (double) compiles.getOrDefault(phase + " c1", 0));
			result.put(phase + " C2 컴파일 수", (double) compiles.getOrDefault(phase + " c2", 0));
		}
		return result;
	}

	private static JsonNode print(Path jfrFile) {
		try {
			Path jfr = ExperimentEnvironment.javaHome().resolve("bin/jfr");
			Process process = new ProcessBuilder(jfr.toString(), "print", "--json", "--events", EVENTS,
					jfrFile.toString())
				.start();
			JsonNode root = new ObjectMapper().readTree(process.getInputStream());
			process.waitFor();
			return root.get("recording").get("events");
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}

	private static JsonNode find(JsonNode events, String type) {
		for (JsonNode event : events) {
			if (event.get("type").asText().equals(type)) {
				return event;
			}
		}
		throw new IllegalStateException(type + " 이벤트가 없다");
	}

	private static String phaseOf(Map<String, double[]> phases, double seconds) {
		for (Map.Entry<String, double[]> phase : phases.entrySet()) {
			if (seconds >= phase.getValue()[0] && seconds < phase.getValue()[1]) {
				return phase.getKey();
			}
		}
		return "그 밖";
	}

	private static double epochSeconds(String text) {
		OffsetDateTime time = OffsetDateTime.parse(text);
		return time.toEpochSecond() + time.getNano() / 1e9;
	}

	private static double mean(List<Double> values) {
		return values.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
	}

	/**
	 * JFR 파일을 지운다.
	 * @param jfrFile 기록 파일
	 */
	public static void delete(Path jfrFile) {
		try {
			Files.deleteIfExists(jfrFile);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
