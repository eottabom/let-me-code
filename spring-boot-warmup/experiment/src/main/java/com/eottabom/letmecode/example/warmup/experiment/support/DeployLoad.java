package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntFunction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 배포 중 부하. k6/deploy.js 로 초당 일정한 건수를 보내고, k6 JSON 출력에서 요청마다 응답 시간과 실패 여부를 읽는다.
 */
public final class DeployLoad implements AutoCloseable {

	/**
	 * 초당 요청 수.
	 */
	public static final int RATE = 600;

	/**
	 * 부하를 주는 시간(초).
	 */
	public static final int DURATION_SECONDS = 120;

	private static final ObjectMapper JSON = new ObjectMapper();

	private final Process process;

	private final Path output;

	private final double startEpochSeconds;

	private DeployLoad(Process process, Path output, double startEpochSeconds) {
		this.process = process;
		this.output = output;
		this.startEpochSeconds = startEpochSeconds;
	}

	/**
	 * 부하를 시작한다.
	 * @param baseUrl 부하를 보낼 주소
	 * @return 실행 중인 부하
	 */
	public static DeployLoad start(String baseUrl) {
		Path output = ExperimentEnvironment.outputDir().resolve("deploy-k6.json");
		Process process = Command.start(
				List.of("k6", "run", "--quiet", "--out", "json=" + output,
						ExperimentEnvironment.moduleDir().resolve("k6/deploy.js").toString()),
				"BASE_URL", baseUrl, "RATE", String.valueOf(RATE), "DURATION", DURATION_SECONDS + "s");
		return new DeployLoad(process, output, System.currentTimeMillis() / 1000.0);
	}

	/**
	 * 측정 전에 기존 Pod 에 부하를 먼저 준다. 오래 트래픽을 받아 온 이전 버전 Pod 와 비슷한 상태로 만들려는 것이다. 결과는 남기지 않는다.
	 * @param baseUrl 부하를 보낼 주소
	 * @param seconds 부하를 주는 시간(초)
	 */
	public static void preload(String baseUrl, int seconds) {
		try {
			int exitCode = Command
				.start(List.of("k6", "run", "--quiet",
						ExperimentEnvironment.moduleDir().resolve("k6/deploy.js").toString()), "BASE_URL", baseUrl,
						"RATE", String.valueOf(RATE), "DURATION", seconds + "s")
				.waitFor();
			if (exitCode != 0) {
				throw new IllegalStateException("k6 가 " + exitCode + " 로 끝났다");
			}
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * 부하를 시작한 뒤 지난 시간.
	 * @return 지난 시간(초)
	 */
	public double elapsedSeconds() {
		return System.currentTimeMillis() / 1000.0 - this.startEpochSeconds;
	}

	/**
	 * 부하가 끝날 때까지 기다린 뒤, 요청마다 [부하 시작 기준 초, 응답 시간(ms), 실패 여부(0, 1)] 를 돌려준다.
	 * @return 요청 목록
	 */
	public List<double[]> finish() {
		try {
			this.process.waitFor();
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
		List<double[]> points = new ArrayList<>();
		try (BufferedReader reader = Files.newBufferedReader(this.output)) {
			String line;
			double[] pending = null;
			while ((line = reader.readLine()) != null) {
				JsonNode node = JSON.readTree(line);
				if (!"Point".equals(node.path("type").asText())) {
					continue;
				}
				String metric = node.get("metric").asText();
				JsonNode data = node.get("data");
				// k6 는 요청 하나마다 http_req_duration 다음에 http_req_failed 를 쓴다.
				if (metric.equals("http_req_duration")) {
					pending = new double[] { epochSeconds(data.get("time").asText()) - this.startEpochSeconds,
							data.get("value").asDouble(), 0 };
				}
				else if (metric.equals("http_req_failed") && pending != null) {
					pending[2] = data.get("value").asDouble();
					points.add(pending);
					pending = null;
				}
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return points;
	}

	@Override
	public void close() {
		this.process.destroy();
		try {
			Files.deleteIfExists(this.output);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * 구간 안 요청의 p99, 최대 응답 시간, 오류율을 남긴다.
	 * @param report 남길 곳
	 * @param prefix 지표 이름 앞에 붙일 말
	 * @param points 요청 목록
	 * @param from 구간 시작(부하 시작 기준 초)
	 * @param to 구간 끝
	 */
	public static void addWindow(Report report, String prefix, List<double[]> points, double from, double to) {
		List<double[]> window = points.stream().filter((point) -> point[0] >= from && point[0] < to).toList();
		List<Double> durations = window.stream().map((point) -> point[1]).toList();
		long errors = window.stream().filter((point) -> point[2] > 0).count();
		report.add(prefix + " p99", percentile(durations, 99));
		report.add(prefix + " 최대", Stats.max(durations));
		report.add(prefix + " 오류율", window.isEmpty() ? 0 : errors * 100.0 / window.size());
	}

	/**
	 * 1초 단위 요청 수, p99, 최대, 오류 건수를 그래프용 TSV 로 남긴다.
	 * @param fileName 결과 폴더에 쓸 파일 이름
	 * @param points 요청 목록
	 * @param phaseOf 초를 받아 구간 이름을 돌려주는 함수
	 */
	public static void writeTimeline(String fileName, List<double[]> points, IntFunction<String> phaseOf) {
		Map<Integer, List<double[]>> bySecond = new TreeMap<>();
		points.forEach((point) -> bySecond.computeIfAbsent((int) point[0], (key) -> new ArrayList<>()).add(point));
		StringBuilder builder = new StringBuilder("부하 시작 기준 초\t요청 수\tp99 (ms)\t최대 (ms)\t오류 건수\t구간\n");
		bySecond.forEach((second, inSecond) -> {
			List<Double> durations = inSecond.stream().map((point) -> point[1]).toList();
			long errors = inSecond.stream().filter((point) -> point[2] > 0).count();
			builder.append(String.format("%d\t%d\t%.2f\t%.2f\t%d\t%s%n", second, inSecond.size(),
					percentile(durations, 99), Stats.max(durations), errors, phaseOf.apply(second)));
		});
		Report.writeSanitized(ExperimentEnvironment.outputDir().resolve(fileName), builder.toString());
	}

	/**
	 * 백분위 값. 정렬한 뒤 그 순위에 있는 값을 쓴다.
	 * @param values 값 목록
	 * @param percentile 백분위 (예: 99)
	 * @return 백분위 값
	 */
	public static double percentile(List<Double> values, int percentile) {
		if (values.isEmpty()) {
			return Double.NaN;
		}
		List<Double> sorted = values.stream().sorted().toList();
		int index = (int) Math.ceil(percentile / 100.0 * sorted.size()) - 1;
		return sorted.get(Math.max(0, index));
	}

	private static double epochSeconds(String text) {
		OffsetDateTime time = OffsetDateTime.parse(text);
		return time.toEpochSecond() + time.getNano() / 1e9;
	}

}
