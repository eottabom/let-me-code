package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;

import com.sun.net.httpserver.HttpServer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;

/**
 * 실험마다 함께 쓰는 MySQL, Redis 컨테이너와 /external 용 스텁 서버. 테스트 JVM 하나에서 한 번만 띄운다.
 */
public final class ExperimentEnvironment {

	private static final String MYSQL_IMAGE = "mysql:8.4";

	private static final String REDIS_IMAGE = "redis:7.4";

	private static final int REDIS_PORT = 6379;

	private static ExperimentEnvironment instance;

	private final MySQLContainer<?> mysql;

	private final GenericContainer<?> redis;

	private final HttpServer stubServer;

	private ExperimentEnvironment(MySQLContainer<?> mysql, GenericContainer<?> redis, HttpServer stubServer) {
		this.mysql = mysql;
		this.redis = redis;
		this.stubServer = stubServer;
	}

	public static synchronized ExperimentEnvironment get() {
		if (instance == null) {
			MySQLContainer<?> mysql = new MySQLContainer<>(MYSQL_IMAGE).withDatabaseName("warmup")
				.withUsername("warmup")
				.withPassword("warmup")
				.withInitScript("init.sql");
			mysql.start();
			GenericContainer<?> redis = new GenericContainer<>(REDIS_IMAGE).withExposedPorts(REDIS_PORT);
			redis.start();
			instance = new ExperimentEnvironment(mysql, redis, startStubServer());
		}
		return instance;
	}

	// /external 이 인터넷을 거치지 않도록 같은 장비에 스텁 응답을 띄운다.
	private static HttpServer startStubServer() {
		try {
			byte[] body = ExperimentEnvironment.class.getResourceAsStream("/stub.json").readAllBytes();
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/stub.json", (exchange) -> {
				exchange.getResponseHeaders().add("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
				exchange.close();
			});
			server.start();
			return server;
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	public String dbHost() {
		return this.mysql.getHost();
	}

	public int dbPort() {
		return this.mysql.getMappedPort(MySQLContainer.MYSQL_PORT);
	}

	public String redisHost() {
		return this.redis.getHost();
	}

	public int redisPort() {
		return this.redis.getMappedPort(REDIS_PORT);
	}

	public String stubUrl() {
		return "http://127.0.0.1:" + this.stubServer.getAddress().getPort();
	}

	public static Path appJar() {
		return Path.of(System.getProperty("app.jar"));
	}

	public static Path javaHome() {
		String javaHome = System.getProperty("app.javaHome", "");
		return javaHome.isBlank() ? Path.of(System.getProperty("java.home")) : Path.of(javaHome);
	}

	/**
	 * spring-boot-warmup 모듈 폴더. k6 스크립트(k6/)와 쿠버네티스 매니페스트(k8s/)를 여기서 찾는다.
	 * @return 모듈 폴더
	 */
	public static Path moduleDir() {
		return Path.of(System.getProperty("experiment.moduleDir"));
	}

	/**
	 * 앱을 띄울 JDK 의 배포판과 버전. JDK 의 release 파일에서 읽는다.
	 * @return 예: Azul Systems, Inc. 25.0.2+10-LTS
	 */
	public static String jdkDescription() {
		try {
			String release = Files.readString(javaHome().resolve("release"));
			return value(release, "IMPLEMENTOR") + " " + value(release, "JAVA_RUNTIME_VERSION");
		}
		catch (IOException ex) {
			return javaHome().toString();
		}
	}

	private static String value(String release, String key) {
		return release.lines()
			.filter((line) -> line.startsWith(key + "="))
			.map((line) -> line.substring(key.length() + 1).replace("\"", ""))
			.findFirst()
			.orElse("?");
	}

	public static int repeat() {
		return Integer.parseInt(System.getProperty("experiment.repeat", "10"));
	}

	public static Path outputDir() {
		try {
			return Files.createDirectories(Path.of(System.getProperty("experiment.outputDir")));
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
