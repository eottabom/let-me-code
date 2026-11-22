package com.eottabom.letmecode.example.jit.target;

/**
 * 실험 2. 성격이 다른 세 메서드를 같은 횟수만큼 불러 각 메서드가 몇 번째 호출 무렵 어느 단계로 컴파일되는지 본다.
 * <ul>
 * <li>{@code squareSides}: 정사각형 변의 수(4)만 돌려준다. HotSpot 이 trivial 로 보는 메서드다.</li>
 * <li>{@code squareArea}: 정사각형 넓이를 계산만 하고 분기나 호출이 없다. 프로파일할 것이 없다.</li>
 * <li>{@code squareOrCircle}: 크기가 짝수면 정사각형, 홀수면 원의 넓이를 구한다. 분기가 있어 C1 이 분기 빈도를
 * 프로파일한다.</li>
 * </ul>
 * 메서드마다 JVM 을 새로 띄워 한 메서드만 부른다. 100 번 부를 때마다 표시 줄을 찍는다.
 */
public final class TierTransition {

	static final int CALLS = 20_000;

	static final int STEP = 100;

	// 결과를 volatile 필드에 써서, 호출 결과를 쓰지 않는다고 보고 계산을 지우는 일을 막는다.
	static volatile long sink;

	private TierTransition() {
	}

	static int squareSides() {
		return 4;
	}

	static long squareArea(long side) {
		return side * side;
	}

	static long squareOrCircle(long size) {
		if (size % 2 == 0) {
			return size * size;
		}
		return size * size * 314 / 100;
	}

	public static void main(String[] args) {
		String target = args[0];
		String[] marks = Marker.lines("calls", STEP, CALLS);
		long sum = 0;
		for (int i = 1; i <= CALLS; i++) {
			sum += switch (target) {
				case "squareSides" -> squareSides();
				case "squareArea" -> squareArea(i);
				case "squareOrCircle" -> squareOrCircle(i);
				default -> throw new IllegalArgumentException(target);
			};
			if (i % STEP == 0) {
				Marker.markAndPause(marks[i / STEP]);
			}
		}
		sink = sum;
	}

}
