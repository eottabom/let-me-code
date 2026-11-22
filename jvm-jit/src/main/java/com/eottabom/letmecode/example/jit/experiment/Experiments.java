package com.eottabom.letmecode.example.jit.experiment;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 실험 진입점. 첫 인자로 실험 이름을 받는다. {@code all} 은 모든 실험을 차례로 실행한다.
 *
 * <pre>
 * ./gradlew :jvm-jit:run --args='tier-transition'
 * ./gradlew :jvm-jit:run --args='modes' -Prepeat=3
 * ./gradlew :jvm-jit:run --args='all'
 * </pre>
 */
public final class Experiments {

	private static final Logger log = LoggerFactory.getLogger(Experiments.class);

	private static final Map<String, Runnable> EXPERIMENTS = new LinkedHashMap<>();

	static {
		EXPERIMENTS.put("overview", OverviewExperiment::run);
		EXPERIMENTS.put("flags", FlagsExperiment::run);
		EXPERIMENTS.put("tier-transition", TierTransitionExperiment::run);
		EXPERIMENTS.put("osr", OsrExperiment::run);
		EXPERIMENTS.put("inlining", InliningExperiment::run);
		EXPERIMENTS.put("deopt", DeoptExperiment::run);
		EXPERIMENTS.put("modes", ModesExperiment::run);
		EXPERIMENTS.put("tiered-events", TieredEventsExperiment::run);
	}

	private Experiments() {
	}

	public static void main(String[] args) {
		String name = (args.length > 0) ? args[0] : "";
		if ("all".equals(name)) {
			EXPERIMENTS.values().forEach(Runnable::run);
			return;
		}
		Runnable experiment = EXPERIMENTS.get(name);
		if (experiment == null) {
			log.error("실험 이름을 넘겨야 한다: {}, all", EXPERIMENTS.keySet());
			System.exit(1);
		}
		experiment.run();
	}

}
