package com.eottabom.letmecode.example.warmup.experiment.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * kind, kubectl, docker 같은 외부 명령을 실행한다.
 */
public final class Command {

	private Command() {
	}

	/**
	 * 명령을 실행하고 표준 출력을 돌려준다. 0 이 아닌 코드로 끝나면 출력과 함께 예외를 던진다.
	 * @param command 명령과 인자
	 * @return 표준 출력과 표준 에러를 합친 출력
	 */
	public static String run(String... command) {
		try {
			Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
			String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			int exitCode = process.waitFor();
			if (exitCode != 0) {
				throw new IllegalStateException(String.join(" ", command) + " 가 " + exitCode + " 로 끝났다\n" + output);
			}
			return output;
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
	 * 명령을 백그라운드로 실행한다. 출력은 버린다.
	 * @param command 명령과 인자
	 * @param env 더할 환경 변수 (이름, 값 순서)
	 * @return 실행 중인 프로세스
	 */
	public static Process start(List<String> command, String... env) {
		ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true)
			.redirectOutput(ProcessBuilder.Redirect.DISCARD);
		for (int i = 0; i + 1 < env.length; i += 2) {
			builder.environment().put(env[i], env[i + 1]);
		}
		try {
			return builder.start();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
