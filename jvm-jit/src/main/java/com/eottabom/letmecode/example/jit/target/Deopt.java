package com.eottabom.letmecode.example.jit.target;

/**
 * 실험 5. 한 가지 타입만 받던 호출에 다른 타입이 들어오면, 그 가정으로 컴파일한 코드를 버리는지(deoptimization) 본다. 앞의 단계에서는
 * Circle 만 넘기고, 표시 줄을 찍은 뒤에는 Square 를 넘긴다.
 */
public final class Deopt {

	static final int CALLS = 50_000;

	static volatile double sink;

	private Deopt() {
	}

	static double area(Shape shape) {
		return shape.area();
	}

	public static void main(String[] args) {
		Shape circle = new Circle(2);
		Shape square = new Square(3);
		double sum = 0;
		for (int i = 0; i < CALLS; i++) {
			sum += area(circle);
		}
		Marker.mark("[mark] Square 시작");
		for (int i = 0; i < CALLS; i++) {
			sum += area(square);
		}
		Marker.mark("[mark] 끝");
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
