# JVM AOT 캐시 비교 결과

- 실행: 2026-12-05, macOS ARM64, Temurin JDK 25.0.4.1, Spring Boot 4.1.2
- JAR SHA-256: `37b2b8f02f43a246ad45e8c95396ec3179e1f4d841b45a36e2de2cdc93edbab4`
- 실행 명령: `AOT_CACHE_REPEAT=10 bash spring-boot-startup/run/12-jvm-aot-cache.sh`
- 비교 조건: 같은 실행 JAR 추출본을 JDK 기본 CDS, AppCDS, JVM AOT 캐시로 실행. `spring.aot.enabled` 는 지정하지 않음
- 각 조건을 한 번 먼저 실행해 집계에서 제외하고, 이후 10회씩 순서를 바꾸어 실행. Ready 뒤 0.5초를 기다리고 `/hello` 를 200회 요청
- Started 는 Spring Boot 시작 로그, Ready 는 `ApplicationReadyEvent`, 서버 요청 시간은 서블릿 필터, 클라이언트 시간은 curl 기준
- `application.jsa`: 46,415,872바이트(44.3 MiB), `application.aot`: 69,451,776바이트(66.2 MiB)
- 파일 사용 여부: 별도 확인 실행에서 `Opened shared archive file application.jsa` 와 `Opened AOT cache application.aot` 확인. AppCDS 사용 거부 로그 없음
- 원자료: `metrics.tsv`. `summary.txt` 는 `run/analyze.py stats` 로 집계한 중앙값, 최솟값, 최댓값

Ready 중앙값은 기본 CDS 2,370ms, AppCDS 1,661ms, JVM AOT 캐시 1,090.5ms 였다. JVM AOT 캐시가 AppCDS 보다 570.5ms 짧았고, 첫 `/hello` 서버 처리 시간은 각각 5.67ms 와 5.84ms 였다. CPU 부하를 고정하지 않아 개별 실행의 편차가 있으며, 같은 결과가 다른 서비스나 환경에서도 나온다는 뜻은 아니다.

2026-12-04 CDS 글의 수치는 별도 빌드와 실행에서 얻었다. 절대 시간을 직접 대조하지 않고, 이 기록의 세 조건만 비교한다.
