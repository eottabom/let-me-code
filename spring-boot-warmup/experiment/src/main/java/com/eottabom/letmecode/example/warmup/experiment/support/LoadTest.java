package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * k6/load.js 로 k6 부하를 주고, 구간별 처리량과 응답 시간을 돌려준다. k6 는 맥에 직접 설치한 것을 쓴다. Docker 로 띄운 k6 는
 * 컨테이너에서 맥으로 가는 네트워크 경로가 흔들려서 첫 몇 초를 비교할 수 없었다.
 */
public final class LoadTest {

	private LoadTest() {
	}

	/**
	 * 부하를 준다.
	 * @return 부하 시작 시각과 구간별 결과
	 */
	public static Result run() {
		Path summaryFile = ExperimentEnvironment.outputDir().resolve("k6-summary.json");
		try {
			Files.deleteIfExists(summaryFile);
			ProcessBuilder builder = new ProcessBuilder("k6", "run", "--quiet",
					ExperimentEnvironment.moduleDir().resolve("k6/load.js").toString())
				.redirectErrorStream(true)
				.redirectOutput(ProcessBuilder.Redirect.DISCARD);
			builder.environment().put("SUMMARY_FILE", summaryFile.toString());
			int exitCode = builder.start().waitFor();
			if (exitCode != 0) {
				throw new IllegalStateException("k6 가 " + exitCode + " 로 끝났다");
			}
			JsonNode summary = new ObjectMapper().readTree(summaryFile.toFile());
			List<Phase> phases = new ArrayList<>();
			for (JsonNode phase : summary.get("phases")) {
				phases.add(new Phase(phase.get("name").asText(),
						phase.get("count").asDouble() / phase.get("seconds").asDouble(), phase.get("avg").asDouble(),
						phase.get("p99").asDouble(), phase.get("max").asDouble()));
			}
			Files.deleteIfExists(summaryFile);
			return new Result(summary.get("start").asLong() / 1000.0, phases);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * k6 결과.
	 *
	 * @param startEpochSeconds 부하를 시작한 시각 (epoch 초)
	 * @param phases 구간별 결과
	 */
	public record Result(double startEpochSeconds, List<Phase> phases) {
	}

	/**
	 * 구간 하나의 결과.
	 *
	 * @param name 구간 이름
	 * @param throughput 초당 요청 수
	 * @param avg 평균 응답 시간 (ms)
	 * @param p99 p99 응답 시간 (ms)
	 * @param max 최대 응답 시간 (ms)
	 */
	public record Phase(String name, double throughput, double avg, double p99, double max) {
	}

}
