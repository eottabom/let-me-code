# Spring AOT JVM 실행 재측정

- 실행: 2026-12-09, macOS ARM64, Temurin JDK 25.0.4.1, Spring Boot 4.1.2
- JAR SHA-256: `37b2b8f02f43a246ad45e8c95396ec3179e1f4d841b45a36e2de2cdc93edbab4`
- 실행 명령: `REPEAT=5 bash spring-boot-startup/run/09-spring-aot.sh`
- 비교: AOT 생성 코드가 포함된 같은 JAR을 일반 모드와 `spring.aot.enabled=true` 모드로 실행했다. AOT 시작 로그를 확인했다.
- 각 API별로 각 모드를 5번 새로 띄웠다. Started와 Ready는 모드마다 15번, 경로의 첫 호출은 경로마다 모드별 5번이다. 조건 순서는 번갈아 바꿨다.
- Ready 확인에는 `/actuator/health/readiness`를 호출했다. 따라서 `/hello`, `/users/1`, `/external` 값은 서버 전체의 첫 HTTP 요청이 아니라 **해당 경로의 첫 호출**이다.
- Ready 확인 0.5초 뒤 같은 경로를 200번 호출했다. 서버 처리 시간은 서블릿 필터 내부 기준이며, Tomcat의 필터 이전 서블릿 초기화는 포함되지 않을 수 있다.
- MySQL 8.4는 Docker, 외부 HTTP 스텁은 macOS에서 실행했다. CPU 부하를 고정하지 않았다.
- 원자료: `metrics.tsv`, 요약 및 실행 순서: `summary.txt`.

| 지표 | 일반 실행 중앙값 | Spring AOT 중앙값 |
| --- | ---: | ---: |
| Started, JVM 시작 기준 | 3,238ms | 2,675ms |
| Ready, JVM 시작 기준 | 3,294ms | 2,745ms |
| 첫 `/hello`, 서버 처리 | 6.61ms | 5.53ms |
| 첫 `/users/1`, 서버 처리 | 238.18ms | 261.43ms |
| 첫 `/external`, 서버 처리 | 58.29ms | 53.48ms |

Ready 중앙값은 549ms(약 16.7%) 줄었다. 2026-12-02의 별도 측정에서는 2,041ms에서 1,705ms로 336ms(약 16.5%) 줄었다. 같은 JAR이지만 실행 시점의 부하가 달라 절대 시간은 직접 대조하지 않는다. 첫 경로 호출의 차이는 두 실행 시점에서 같은 방향으로 반복되지 않았다. 이번 Ready 범위도 일반 실행 2,816~8,222ms, Spring AOT 2,344~6,372ms로 넓고 서로 겹친다.
