package com.eottabom.letmecode.example.jit.target;

/**
 * 도입 예제. 블로그 글 앞부분의 JIT 컴파일 과정 그림을 그대로 실행한다.
 * <ul>
 * <li>{@code loadConfig}: 시작할 때 한 번만 부른다.</li>
 * <li>{@code printStats}: area 를 1,000 번 부를 때마다 한 번, 가끔 부른다.</li>
 * <li>{@code area}: 계속 부른다. 앞의 30,000 번은 Circle, 표시 줄을 찍은 뒤 10,000 번은 Square 를 넘긴다.</li>
 * </ul>
 * area 를 500 번 부를 때마다 표시 줄을 찍고 잠깐 멈춘다.
 */
public final class Overview {

	static final int CIRCLE_CALLS = 30_000;

	static final int SQUARE_CALLS = 10_000;

	/** 표시 줄을 찍는 간격(area 호출 수). */
	public static final int STEP = 500;

	static final int STATS_EVERY = 1_000;

	// 결과를 volatile 필드에 써서, 호출 결과를 쓰지 않는다고 보고 계산을 지우는 일을 막는다.
	static volatile double sink;

	private Overview() {
	}

	static double loadConfig() {
		return Double.parseDouble("2.0");
	}

	static void printStats(int calls, double sum) {
		sink = sum / calls;
	}

	static double area(Shape shape) {
		return shape.area();
	}

	public static void main(String[] args) {
		String[] marks = Marker.lines("calls", STEP, CIRCLE_CALLS + SQUARE_CALLS);
		Shape circle = new Circle(loadConfig());
		Shape square = new Square(3);
		double sum = 0;
		for (int i = 1; i <= CIRCLE_CALLS + SQUARE_CALLS; i++) {
			if (i == CIRCLE_CALLS + 1) {
				Marker.markAndPause("[mark] Square 시작");
			}
			sum += area((i <= CIRCLE_CALLS) ? circle : square);
			if (i % STATS_EVERY == 0) {
				printStats(i, sum);
			}
			if (i % STEP == 0) {
				Marker.markAndPause(marks[i / STEP]);
			}
		}
		sink = sum;
	}

	interface Shape {

		double area();

	}

	record Circle(double r) implements Shape {

		@Override
		public double area() {
			return 3.14159 * this.r * this.r;
		}

	}

	record Square(double side) implements Shape {

		@Override
		public double area() {
			return this.side * this.side;
		}

	}

}
