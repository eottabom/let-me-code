package com.eottabom.letmecode.example.jit.target;

/**
 * 대상 프로그램이 지금 어디를 실행하는지 표준 출력에 남긴다.
 * <p>
 * {@code -XX:+PrintCompilation} 로그와 같은 표준 출력에 찍어서, 로그 줄과 표시 줄의 순서로 컴파일 시점을 본다. 표시 줄은 미리
 * 만든 문자열 상수를 한 번에 찍어서, 두 번에 나눠 찍을 때 그 사이에 컴파일 로그가 끼어드는 일을 막는다.
 */
final class Marker {

	private Marker() {
	}

	static void mark(String line) {
		System.out.println(line);
	}

	/**
	 * 표시 줄을 찍고 잠깐 멈춘다. 컴파일은 컴파일러 스레드에서 따로 진행되므로, 멈추지 않으면 컴파일 로그가 찍히기 전에 main 스레드가 수백 번을 더
	 * 부른다. 멈추는 동안 쌓인 컴파일 요청이 로그에 먼저 찍히게 해서, 로그 줄이 실제로 요청된 호출 구간 가까이에 오게 한다.
	 * @param line 표시 줄
	 */
	static void markAndPause(String line) {
		System.out.println(line);
		try {
			Thread.sleep(2);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * {@code [mark] <이름>=<값>} 줄을 미리 만들어 둔다. 실행 중에 문자열을 이어 붙이면 그 코드도 컴파일 대상이 되어 로그에 섞인다.
	 * @param name 이름
	 * @param step 간격
	 * @param last 마지막 값
	 * @return 인덱스 i 에 {@code (i * step)} 값을 담은 줄
	 */
	static String[] lines(String name, int step, int last) {
		String[] lines = new String[last / step + 1];
		for (int i = 0; i < lines.length; i++) {
			lines[i] = new StringBuilder("[mark] ").append(name).append('=').append(i * step).toString();
		}
		return lines;
	}

}
