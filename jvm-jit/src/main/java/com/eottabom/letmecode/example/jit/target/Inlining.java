package com.eottabom.letmecode.example.jit.target;

/**
 * 실험 4. 크기가 다른 세 메서드를 자주 부르는 메서드를 컴파일할 때 각 메서드를 호출한 쪽에 합치는지(inlining) 본다.
 * <ul>
 * <li>{@code squareArea}: 바이트코드가 35 바이트보다 작다. C1 의 C1MaxInlineSize, C2 의 MaxInlineSize(자주
 * 불리지 않는 메서드 기준)가 35 바이트다.</li>
 * <li>{@code triangleArea}: 35 바이트보다 크고 C2 의 FreqInlineSize(자주 불리는 메서드 기준, 325 바이트) 보다
 * 작다.</li>
 * <li>{@code manyShapesArea}: 325 바이트보다 크다.</li>
 * </ul>
 */
public final class Inlining {

	static final int CALLS = 30_000;

	static volatile double sink;

	private Inlining() {
	}

	// 정사각형 넓이
	static double squareArea(double side) {
		return side * side;
	}

	// 세 변의 길이로 삼각형 넓이를 구한다 (헤론의 공식). 삼각형이 될 수 없으면 0
	static double triangleArea(double a, double b, double c) {
		if (a + b <= c || a + c <= b || b + c <= a) {
			return 0;
		}
		double s = (a + b + c) / 2;
		return Math.sqrt(s * (s - a) * (s - b) * (s - c));
	}

	// 크기를 조금씩 바꾼 정다각형 40개의 넓이를 한 줄씩 더한다. 바이트코드를 325 바이트보다 크게 만들려고 풀어 썼다
	static double manyShapesArea(double size) {
		double sum = 0;
		sum += 1.0 * (size + 1) * (size + 1);
		sum += 3.14159 * (size + 2) * (size + 2);
		sum += 0.43301 * (size + 3) * (size + 3);
		sum += 2.59808 * (size + 4) * (size + 4);
		sum += 4.82843 * (size + 5) * (size + 5);
		sum += 1.0 * (size + 6) * (size + 6);
		sum += 3.14159 * (size + 7) * (size + 7);
		sum += 0.43301 * (size + 8) * (size + 8);
		sum += 2.59808 * (size + 9) * (size + 9);
		sum += 4.82843 * (size + 10) * (size + 10);
		sum += 1.0 * (size + 11) * (size + 11);
		sum += 3.14159 * (size + 12) * (size + 12);
		sum += 0.43301 * (size + 13) * (size + 13);
		sum += 2.59808 * (size + 14) * (size + 14);
		sum += 4.82843 * (size + 15) * (size + 15);
		sum += 1.0 * (size + 16) * (size + 16);
		sum += 3.14159 * (size + 17) * (size + 17);
		sum += 0.43301 * (size + 18) * (size + 18);
		sum += 2.59808 * (size + 19) * (size + 19);
		sum += 4.82843 * (size + 20) * (size + 20);
		sum += 1.0 * (size + 21) * (size + 21);
		sum += 3.14159 * (size + 22) * (size + 22);
		sum += 0.43301 * (size + 23) * (size + 23);
		sum += 2.59808 * (size + 24) * (size + 24);
		sum += 4.82843 * (size + 25) * (size + 25);
		sum += 1.0 * (size + 26) * (size + 26);
		sum += 3.14159 * (size + 27) * (size + 27);
		sum += 0.43301 * (size + 28) * (size + 28);
		sum += 2.59808 * (size + 29) * (size + 29);
		sum += 4.82843 * (size + 30) * (size + 30);
		sum += 1.0 * (size + 31) * (size + 31);
		sum += 3.14159 * (size + 32) * (size + 32);
		sum += 0.43301 * (size + 33) * (size + 33);
		sum += 2.59808 * (size + 34) * (size + 34);
		sum += 4.82843 * (size + 35) * (size + 35);
		sum += 1.0 * (size + 36) * (size + 36);
		sum += 3.14159 * (size + 37) * (size + 37);
		sum += 0.43301 * (size + 38) * (size + 38);
		sum += 2.59808 * (size + 39) * (size + 39);
		sum += 4.82843 * (size + 40) * (size + 40);
		return sum;
	}

	static double sumAreas(double size) {
		return squareArea(size) + triangleArea(size, size + 1, size + 2) + manyShapesArea(size);
	}

	public static void main(String[] args) {
		double sum = 0;
		for (int i = 1; i <= CALLS; i++) {
			sum += sumAreas(i);
		}
		sink = sum;
	}

}
