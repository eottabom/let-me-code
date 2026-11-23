package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 실험 진행 로그와 측정값을 화면과 결과 폴더에 함께 남긴다.
 * <ul>
 * <li>{@code <실험>.txt}: 화면에 찍힌 진행 로그와 요약</li>
 * <li>{@code <실험>.metrics.tsv}: 실행마다 모은 값</li>
 * </ul>
 */
public final class Report {

	private static final Logger log = LoggerFactory.getLogger(Report.class);

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

	private final Path textFile;

	private final Path metricsFile;

	private final Map<String, List<Double>> metrics = new LinkedHashMap<>();

	public Report(String experiment) {
		Path outputDir = ExperimentEnvironment.outputDir();
		this.textFile = outputDir.resolve(experiment + ".txt");
		this.metricsFile = outputDir.resolve(experiment + ".metrics.tsv");
		write(this.textFile, "", StandardOpenOption.TRUNCATE_EXISTING);
		write(this.metricsFile, "", StandardOpenOption.TRUNCATE_EXISTING);
		print("JDK: " + ExperimentEnvironment.jdkDescription());
	}

	public void log(String message) {
		print("\n[" + LocalTime.now().format(TIME) + "] " + message);
	}

	public void print(String line) {
		log.info(line);
		write(this.textFile, line + "\n", StandardOpenOption.APPEND);
	}

	public void add(String metric, double value) {
		this.metrics.computeIfAbsent(metric, (key) -> new ArrayList<>()).add(value);
		write(this.metricsFile, metric + "\t" + value + "\n", StandardOpenOption.APPEND);
	}

	/**
	 * 지표별 개수, 중앙값, 최솟값, 최댓값을 처음 나온 순서대로 출력한다.
	 * @param title 요약 제목
	 */
	public void summarize(String title) {
		log(title);
		int width = this.metrics.keySet().stream().mapToInt(String::length).max().orElse(6);
		print(String.format("%-" + width + "s  %3s  %9s  %9s  %9s", "지표", "n", "중앙값", "최소", "최대"));
		this.metrics.forEach((name, values) -> print(String.format("%-" + width + "s  %3d  %9.2f  %9.2f  %9.2f", name,
				values.size(), Stats.median(values), Stats.min(values), Stats.max(values))));
	}

	/**
	 * 로그를 결과로 남길 때 개인 경로와 사용자 이름을 지운다. 경로가 들어간 앱 시작 줄은 통째로 뺀다.
	 * @param file 쓸 파일
	 * @param content 내용
	 */
	public static void writeSanitized(Path file, String content) {
		String home = System.getProperty("user.home");
		String user = System.getProperty("user.name");
		String sanitized = content.lines()
			.filter((line) -> !line.contains("Starting WarmupApplication using Java"))
			.map((line) -> line.replace(home, "~").replace(user, "user"))
			.reduce(new StringBuilder(), (builder, line) -> builder.append(line).append('\n'), StringBuilder::append)
			.toString();
		write(file, sanitized, StandardOpenOption.TRUNCATE_EXISTING);
	}

	private static void write(Path file, String text, StandardOpenOption option) {
		try {
			Files.writeString(file, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
					option);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
