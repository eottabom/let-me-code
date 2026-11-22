package com.eottabom.letmecode.example.jit.target;

/**
 * 실험 3. 한 번만 부르는 메서드 안의 긴 루프가 실행 도중에 컴파일되는지(OSR) 본다. 루프를 5,000 번 돌 때마다 표시 줄을 찍는다.
 */
public final class Osr {

	static final int ITERATIONS = 200_000;

	static final int STEP = 5_000;

	static volatile long sink;

	private Osr() {
	}

	// 변의 길이가 1 부터 200,000 까지인 정사각형의 넓이를 모두 더한다
	static long totalSquareArea(String[] marks) {
		long sum = 0;
		for (int i = 1; i <= ITERATIONS; i++) {
			sum += (long) i * i;
			if (i % STEP == 0) {
				Marker.markAndPause(marks[i / STEP]);
			}
		}
		return sum;
	}

	public static void main(String[] args) {
		sink = totalSquareArea(Marker.lines("loop", STEP, ITERATIONS));
	}

}
