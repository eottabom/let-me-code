package com.eottabom.letmecode.example.jit.target;

import java.util.Arrays;

/**
 * 실험 6. 같은 작업을 여러 번 부르며 호출마다 걸린 시간을 잰다. 실행 모드(-Xint, C1 만, C2 만, 기본)를 바꿔 같은 프로그램을 띄운다.
 * <p>
 * 구간마다 중앙값을 {@code [time]} 줄 하나로 찍는다. 결과는 volatile 필드에 써서 계산이 지워지지 않게 한다.
 * <p>
 * 첫 인자가 {@code log} 이면 100 번마다 표시 줄을 찍고(멈추지 않는다), 끝난 뒤 {@code [fast<=기준] 호출} 줄로 그 호출부터
 * 200 번 연속 기준 이하가 된 첫 호출을 찍는다. 컴파일 로그와 함께 실제로 빨라진 호출을 보려는 용도다.
 */
public final class Modes {

	static final int CALLS = 20_000;

	// 1번째, 2번째, 3~10, 11~100, 101~1000, 1001~5000, 5001~10000, 10001~20000 번째 호출
	static final int[][] BUCKETS = { { 1, 1 }, { 2, 2 }, { 3, 10 }, { 11, 100 }, { 101, 1_000 }, { 1_001, 5_000 },
			{ 5_001, 10_000 }, { 10_001, 20_000 } };

	static final int LOG_STEP = 100;

	static final int FAST_RUN = 200;

	static final long[] FAST_LIMITS = { 1_000, 400 };

	static volatile long sink;

	private Modes() {
	}

	// 크기 256개를 받아, 짝수는 정사각형, 홀수는 원으로 보고 (원주율은 3 으로 어림) 넓이를 모두 더한다
	static long totalArea(int[] sizes) {
		long sum = 0;
		for (int size : sizes) {
			if (size % 2 == 0) {
				sum += (long) size * size;
			}
			else {
				sum += (long) size * size * 3;
			}
		}
		return sum;
	}

	public static void main(String[] args) {
		boolean log = args.length > 0 && "log".equals(args[0]);
		String[] marks = Marker.lines("calls", LOG_STEP, CALLS);
		int[] sizes = new int[256];
		for (int i = 0; i < sizes.length; i++) {
			sizes[i] = i + 1;
		}
		long[] elapsed = new long[CALLS + 1];
		long sum = 0;
		for (int i = 1; i <= CALLS; i++) {
			long start = System.nanoTime();
			sum += totalArea(sizes);
			elapsed[i] = System.nanoTime() - start;
			if (log && i % LOG_STEP == 0) {
				Marker.mark(marks[i / LOG_STEP]);
			}
		}
		sink = sum;
		if (log) {
			for (long limit : FAST_LIMITS) {
				System.out.println("[fast<=" + limit + "] " + firstFast(elapsed, limit));
			}
			return;
		}
		StringBuilder line = new StringBuilder("[time]");
		for (int[] bucket : BUCKETS) {
			long[] values = Arrays.copyOfRange(elapsed, bucket[0], bucket[1] + 1);
			Arrays.sort(values);
			line.append(' ').append(values[values.length / 2]);
		}
		System.out.println(line);
	}

	// 그 호출부터 FAST_RUN 번 연속으로 limit 이하인 첫 호출, 없으면 -1
	static int firstFast(long[] elapsed, long limit) {
		int run = 0;
		for (int i = 1; i < elapsed.length; i++) {
			run = (elapsed[i] <= limit) ? run + 1 : 0;
			if (run == FAST_RUN) {
				return i - FAST_RUN + 1;
			}
		}
		return -1;
	}

}
