package com.eottabom.letmecode.example.jit.experiment.support;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code -Xlog:jit+compilation=debug:stdout:none} 로그와 {@code [mark]} 표시 줄을 함께 읽는다. 컴파일
 * 줄마다 바로 앞에 찍힌 표시 줄의 값을 붙인다.
 */
public final class CompileLog {

	/** JVM 이 컴파일 로그를 표준 출력에 데코레이션 없이 찍게 하는 옵션. */
	public static final String LOG_OPTION = "-Xlog:jit+compilation=debug:stdout:none";

	// " 27 3 com.example.Foo::bar (20 bytes)" 또는 OSR 이면 " 15 % 3 com.example.Foo::bar @ 4
	// (60 bytes)".
	// -XX:-TieredCompilation 이면 단계 숫자가 빠지는데, 이때는 C2 만 쓰므로 Tier 4 로 읽는다.
	private static final Pattern COMPILE = Pattern.compile(
			"^\\s*(\\d+)\\s+([%sbn! ]*?)\\s*(\\d)?\\s+(\\S+::\\S+)(?:\\s+@\\s+\\d+)?\\s+\\(\\d+ bytes\\)\\s*(.*)$");

	private static final int C2_ONLY_LEVEL = 4;

	private static final Pattern MARK = Pattern.compile("^\\[mark] \\S+=(\\d+)$");

	private final List<Event> events = new ArrayList<>();

	public CompileLog(String output) {
		long mark = 0;
		for (String line : output.lines().toList()) {
			Matcher markMatcher = MARK.matcher(line);
			if (markMatcher.matches()) {
				mark = Long.parseLong(markMatcher.group(1));
				continue;
			}
			Matcher matcher = COMPILE.matcher(line);
			if (matcher.matches()) {
				int level = (matcher.group(3) != null) ? Integer.parseInt(matcher.group(3)) : C2_ONLY_LEVEL;
				this.events.add(new Event(mark, level, matcher.group(2).contains("%"), matcher.group(4),
						matcher.group(5).trim()));
			}
		}
	}

	/**
	 * 메서드가 처음으로 그 단계로 컴파일되기 시작했을 때 바로 앞에 찍힌 표시 값.
	 * @param method {@code 클래스::메서드} 의 끝부분
	 * @param level 단계
	 * @param osr 컴파일이 OSR 이면 true
	 * @return 표시 값, 없으면 -1
	 */
	public long firstMark(String method, int level, boolean osr) {
		return this.events.stream()
			.filter((event) -> event.method().endsWith(method) && event.level() == level && event.osr() == osr
					&& event.note().isEmpty())
			.mapToLong(Event::mark)
			.findFirst()
			.orElse(-1);
	}

	public List<Event> events(String method) {
		return this.events.stream().filter((event) -> event.method().endsWith(method)).toList();
	}

	/**
	 * 컴파일 로그 한 줄.
	 *
	 * @param mark 바로 앞에 찍힌 표시 값
	 * @param level 컴파일 단계 (0~4)
	 * @param osr OSR 컴파일 여부
	 * @param method 클래스::메서드
	 * @param note 줄 끝의 설명 (예: made not entrant: not used)
	 */
	public record Event(long mark, int level, boolean osr, String method, String note) {
	}

}
