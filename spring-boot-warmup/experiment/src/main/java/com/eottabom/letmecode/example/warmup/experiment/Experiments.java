package com.eottabom.letmecode.example.warmup.experiment;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 실험 진입점. 첫 인자로 실험 이름을 받는다.
 *
 * <pre>
 * ./gradlew :spring-boot-warmup:experiment:run --args='first-request'
 * ./gradlew :spring-boot-warmup:experiment:run --args='burst' -Prepeat=3
 * ./gradlew :spring-boot-warmup:experiment:run --args='rolling-update 500m 1 2'
 * </pre>
 */
public final class Experiments {

	private static final Logger log = LoggerFactory.getLogger(Experiments.class);

	private static final Map<String, Consumer<String[]>> EXPERIMENTS = new LinkedHashMap<>();

	static {
		EXPERIMENTS.put("first-request", FirstRequest::run);
		EXPERIMENTS.put("burst", Burst::run);
		EXPERIMENTS.put("rolling-update", RollingUpdate::run);
		EXPERIMENTS.put("blue-green", BlueGreen::run);
	}

	private Experiments() {
	}

	public static void main(String[] args) {
		Consumer<String[]> experiment = (args.length > 0) ? EXPERIMENTS.get(args[0]) : null;
		if (experiment == null) {
			log.error("실험 이름을 넘겨야 한다: {}", EXPERIMENTS.keySet());
			System.exit(1);
		}
		experiment.accept(Arrays.copyOfRange(args, 1, args.length));
		// Testcontainers 와 스텁 서버 스레드가 남아 있어도 끝나도록 명시적으로 종료한다.
		System.exit(0);
	}

}
