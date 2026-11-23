package com.eottabom.letmecode.example.warmup;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Warm-up 설정.
 *
 * @param iterations 경로 목록을 몇 번 반복해서 부를지. 0 이면 Warm-up 을 하지 않는다.
 * @param paths 부를 경로. 상태를 바꾸지 않는 조회 API 만 넣는다.
 * @param timeout 요청 하나의 연결, 응답 제한 시간
 * @param mode HTTP 면 자기 API 를 HTTP 로 부르고, DIRECT 면 DB, Redis, 외부 API 클라이언트를 직접 한 번씩 쓴다
 */
@ConfigurationProperties("warmup")
public record WarmupProperties(int iterations, List<String> paths, Duration timeout, Mode mode) {

	/**
	 * Warm-up 방식.
	 */
	public enum Mode {

		/**
		 * 자기 API 를 HTTP 로 부른다.
		 */
		HTTP,

		/**
		 * DB, Redis, 외부 API 클라이언트를 직접 한 번씩 쓴다.
		 */
		DIRECT

	}

}
