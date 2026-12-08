# JVM AOT 캐시 Ready 직후 RSS 비교

- 실행: 2026-12-08, macOS ARM64, Temurin JDK 25.0.4.1, Spring Boot 4.1.2
- 실행 명령: `MEMORY_REPEAT=10 bash spring-boot-startup/run/13-jvm-aot-memory.sh`
- JAR SHA-256: `37b2b8f02f43a246ad45e8c95396ec3179e1f4d841b45a36e2de2cdc93edbab4` (2026-12-05 시작 시간 비교와 동일)
- 비교: 같은 실행 JAR 추출본에서 JDK 기본 CDS, AppCDS, JVM AOT 캐시. AppCDS 와 AOT 캐시는 각각 `onRefresh` 훈련 실행으로 새로 만들었다.
- 측정: 각 조건을 한 번 먼저 실행해 제외하고, 이후 10회씩 순서를 바꿔 실행했다. `ApplicationReadyEvent` 로그 확인 0.5초 뒤 macOS `ps -o rss=` 로 RSS 를 KiB 단위로 읽었다. Ready 확인에 HTTP 요청은 보내지 않았다.
- 캐시 확인: 별도 실행에서 AppCDS 의 `Opened shared archive file application.jsa`, JVM AOT 캐시의 `Using AOT-linked classes: true` 를 확인했다.
- 원자료: `metrics.tsv`. 결과 로그와 추출본은 `results/latest/` 에 남긴다.

| 조건 | RSS 중앙값 | 최소~최대 |
| --- | ---: | ---: |
| JDK 기본 CDS | 271.83 MiB | 265.31~299.34 MiB |
| AppCDS | 288.70 MiB | 284.98~319.88 MiB |
| JVM AOT 캐시 | 294.46 MiB | 290.25~316.00 MiB |

이번 앱에서 Ready 직후 RSS 중앙값은 AOT 캐시 사용 시 줄지 않았다. RSS 는 공유 페이지를 프로세스마다 포함할 수 있어 여러 인스턴스의 총 메모리 비용이나 캐시의 공유 효과를 직접 보여 주지 않는다. 한 시점에서 한 번씩만 읽었으며, 요청 처리 뒤의 RSS, 최대 RSS, 힙 사용량, 컨테이너 메모리는 재지 않았다. 조건별 범위가 겹치므로 작은 차이의 원인이나 일반적인 효과를 이 자료만으로 판단하지 않는다.
