package com.eottabom.letmecode.example.warmup.experiment;

import java.util.List;
import java.util.Map;

import com.eottabom.letmecode.example.warmup.experiment.support.AppLog;
import com.eottabom.letmecode.example.warmup.experiment.support.AppProcess;
import com.eottabom.letmecode.example.warmup.experiment.support.ExperimentEnvironment;
import com.eottabom.letmecode.example.warmup.experiment.support.Report;
import com.eottabom.letmecode.example.warmup.experiment.support.Requests;
import com.eottabom.letmecode.example.warmup.experiment.support.Sleep;
import com.eottabom.letmecode.example.warmup.experiment.support.Stats;

/**
 * 효과 1. Warm-up 조건(없음, HTTP 1번, HTTP 1000번, 직접 1번)에 따라 첫 요청과 반복 요청의 서버 처리 시간이 어떻게 달라지는지
 * 잰다. HTTP 는 자기 API 를 불러 두는 방식이고, 직접은 DB, Redis, 외부 API 클라이언트만 한 번씩 써 두는 방식이다.
 * <p>
 * API 하나마다 앱을 새로 띄우고, Ready 를 확인한 뒤 같은 연결로 200번 부른다. 다른 API 의 첫 요청 비용이 섞이지 않게 하려는 것이다.
 * 1번째, 2~10번째, 11~200번째로 나눠 실행마다 구간 중앙값을 내고, 다시 실행 횟수만큼의 중앙값, 최솟값, 최댓값으로 묶는다.
 */
final class FirstRequest {

	// 조건 이름, Warm-up 반복 횟수, Warm-up 모드
	private static final List<Condition> CONDITIONS = List.of(new Condition("warmup=0", 0, "http"),
			new Condition("warmup=1", 1, "http"), new Condition("warmup=1000", 1000, "http"),
			new Condition("direct=1", 1, "direct"));

	private static final List<String> PATHS = List.of("/hello", "/users/1", "/products/1", "/external");

	private static final int CALLS = 200;

	private FirstRequest() {
	}

	static void run(String[] args) {
		Report report = new Report("first-request");
		int repeat = ExperimentEnvironment.repeat();
		AppProcess.discardRun(report);
		for (Condition condition : CONDITIONS) {
			for (String path : PATHS) {
				for (int run = 1; run <= repeat; run++) {
					report.log(condition.name() + " " + path + " 실행 " + run + "/" + repeat);
					measure(report, condition, path, run == 1);
				}
			}
		}
		report.summarize("실행 " + repeat + "번씩 요약 (ms, 서버 처리 시간은 실행마다 구간 중앙값을 낸 뒤 다시 묶은 값)");
	}

	private static void measure(Report report, Condition condition, String path, boolean first) {
		String prefix = condition.name() + " ";
		try (AppProcess app = AppProcess.start("first-request",
				Map.of("WARMUP_ITERATIONS", String.valueOf(condition.iterations()), "WARMUP_MODE", condition.mode()),
				List.of())) {
			app.waitReady();
			Sleep.millis(500);
			Requests.callRepeatedly(path, CALLS);
			String log = app.log();
			List<Double> server = AppLog.serverMillis(log, path);
			report.add(prefix + path + " 1번째", server.get(0));
			report.add(prefix + path + " 2~10번째", Stats.median(server.subList(1, 10)));
			report.add(prefix + path + " 11~200번째", Stats.median(server.subList(10, server.size())));
			report.add(prefix + "Ready (JVM 시작 기준)", AppLog.timelineMillis(log, "ApplicationReadyEvent"));
			AppLog.warmupMillis(log).ifPresent((millis) -> report.add(prefix + "Warm-up 시간", millis));
			if (first && path.equals("/users/1")) {
				// 커넥션 풀이 어느 스레드에서, Ready 전후 언제 시작됐는지 보려고 첫 실행의 앱 로그를 남긴다.
				app.keepLog("first-request." + condition.name().replace('=', '-') + ".first.app.txt");
			}
		}
	}

	private record Condition(String name, int iterations, String mode) {
	}

}
