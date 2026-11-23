package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

/**
 * 같은 연결로 경로를 차례로 부르는 클라이언트. 첫 요청에는 이 클라이언트의 첫 연결 비용도 들어가므로, 비교는 서버 안에서 잰 시간([request]
 * 로그)으로 한다.
 */
public final class Requests {

	private Requests() {
	}

	/**
	 * 경로를 횟수만큼 차례로 부른다.
	 * @param path 부를 경로
	 * @param count 횟수
	 */
	public static void callRepeatedly(String path, int count) {
		HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
		HttpRequest request = HttpRequest.newBuilder(URI.create(AppProcess.BASE_URL + path)).build();
		List<Integer> failures = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			try {
				int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
				if (status != 200) {
					failures.add(status);
				}
			}
			catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(ex);
			}
		}
		if (!failures.isEmpty()) {
			throw new IllegalStateException(path + " 이 200 이 아닌 응답을 돌려줬다: " + failures);
		}
	}

}
