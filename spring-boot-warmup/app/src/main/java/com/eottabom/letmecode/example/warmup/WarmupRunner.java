package com.eottabom.letmecode.example.warmup;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

// Ready 전에 첫 요청이 하던 일을 미리 해 둔다.
// Runner 는 포트가 열린 뒤, ApplicationReadyEvent 전에 실행되므로 Warm-up 이 끝날 때까지 readiness 는 503 이다.
// HTTP 모드는 자기 API 를 불러 Tomcat, 필터, DispatcherServlet, JSON 변환 경로까지 실행하고,
// DIRECT 모드는 DB, Redis, 외부 API 클라이언트만 직접 한 번씩 써서 연결만 미리 맺는다.
@Component
class WarmupRunner implements ApplicationRunner {

	// RequestTimingFilter 가 이 헤더가 붙은 요청은 순번을 매기지 않는다.
	static final String WARMUP_HEADER = "X-Warmup";

	private static final Logger log = LoggerFactory.getLogger(WarmupRunner.class);

	private final RestClient.Builder restClientBuilder;

	private final Environment environment;

	private final WarmupProperties properties;

	private final JdbcClient jdbcClient;

	private final StringRedisTemplate redis;

	private final RestClient externalClient;

	WarmupRunner(RestClient.Builder restClientBuilder, Environment environment, WarmupProperties properties,
			JdbcClient jdbcClient, StringRedisTemplate redis, RestClient externalClient) {
		this.restClientBuilder = restClientBuilder;
		this.environment = environment;
		this.properties = properties;
		this.jdbcClient = jdbcClient;
		this.redis = redis;
		this.externalClient = externalClient;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (this.properties.iterations() <= 0) {
			return;
		}
		long started = System.nanoTime();
		int failures = (this.properties.mode() == WarmupProperties.Mode.DIRECT) ? warmupDirectly() : warmupOverHttp();
		long millis = (System.nanoTime() - started) / 1_000_000;
		log.info("[warmup] {} 모드 {}번, {}ms, 실패 {}건", this.properties.mode(), this.properties.iterations(), millis,
				failures);
	}

	private int warmupOverHttp() {
		// 포트는 웹 서버가 뜬 뒤에 정해져서, 생성자가 아니라 여기서 읽는다.
		String port = this.environment.getRequiredProperty("local.server.port");
		RestClient client = this.restClientBuilder.baseUrl("http://localhost:" + port)
			.requestFactory(requestFactory(this.properties.timeout()))
			.defaultHeader(WARMUP_HEADER, "true")
			.build();
		int failures = 0;
		for (int i = 0; i < this.properties.iterations(); i++) {
			for (String path : this.properties.paths()) {
				try {
					client.get().uri(path).retrieve().toBodilessEntity();
				}
				catch (RuntimeException ex) {
					// 외부 API 가 잠깐 느린 것만으로 시작이 실패하지 않게, 로그만 남기고 넘어간다.
					log.warn("[warmup] {} 실패: {}", path, ex.getMessage());
					failures++;
				}
			}
		}
		return failures;
	}

	private int warmupDirectly() {
		int failures = 0;
		for (int i = 0; i < this.properties.iterations(); i++) {
			try {
				this.jdbcClient.sql("select 1").query(Integer.class).single();
				this.redis.opsForValue().get("warmup");
				// 컨트롤러가 쓰는 것과 같은 클라이언트 빈을 불러야 실제 요청의 연결이 준비된다.
				this.externalClient.get().uri("/stub.json").retrieve().toBodilessEntity();
			}
			catch (RuntimeException ex) {
				log.warn("[warmup] 실패: {}", ex.getMessage());
				failures++;
			}
		}
		return failures;
	}

	private static SimpleClientHttpRequestFactory requestFactory(Duration timeout) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(timeout);
		requestFactory.setReadTimeout(timeout);
		return requestFactory;
	}

}
