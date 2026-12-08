# JVM AOT 캐시 Docker 메모리 비교

- 실행: 2026-12-08, Docker Desktop Linux ARM64, Temurin JDK 25.0.4, Spring Boot 4.1.2
- JAR SHA-256: `37b2b8f02f43a246ad45e8c95396ec3179e1f4d841b45a36e2de2cdc93edbab4`
- 실행 명령: `MEMORY_REPEAT=10 bash spring-boot-startup/run/14-jvm-aot-docker-memory.sh`
- Docker 제한: 메모리 1 GiB, 스왑 없음. 1 GiB 는 비교를 위한 테스트 조건이며 운영 권장값이 아니다.
- 힙: `InitialRAMPercentage=70`, `MaxRAMPercentage=70`을 훈련과 측정 실행에 동일하게 지정했다. 컨테이너에서 확인한 시작 힙과 최대 힙은 모두 752,877,568바이트였다.
- 비교: 같은 JAR 추출본에서 JDK 기본 CDS, AppCDS, JVM AOT 캐시를 실행했다. AppCDS 와 AOT 캐시는 각각 `onRefresh` 훈련 실행으로 만들었다.
- 측정: 각 조건의 첫 실행을 제외하고 10번씩 번갈아 실행했다. `ApplicationReadyEvent` 로그 확인 0.5초 뒤 `/proc/1/status`의 `VmRSS`와 cgroup v2의 `memory.current`를 읽었다. HTTP 요청은 보내지 않았다.
- 확인: 별도 실행에서 AppCDS 아카이브 열기와 `Using AOT-linked classes: true`를 확인했다.
- 원자료: `metrics.tsv`. `summary.txt`, `cds-check.txt`, `aot-check.txt`에 측정 및 캐시 확인 로그를 보관한다.

| 방식 | 프로세스 메모리 중앙값 | 최소~최대 | 컨테이너 전체 메모리 중앙값 | 최소~최대 |
| --- | ---: | ---: | ---: | ---: |
| JDK 기본 CDS | 289.64 MiB | 281.61~304.29 MiB | 293.52 MiB | 285.25~307.67 MiB |
| AppCDS | 336.02 MiB | 308.00~346.18 MiB | 361.97 MiB | 334.26~372.46 MiB |
| JVM AOT 캐시 | 285.10 MiB | 269.89~292.95 MiB | 327.28 MiB | 307.09~336.99 MiB |

프로세스 메모리에서는 AOT 캐시와 기본 CDS의 범위가 겹쳤다. 컨테이너 전체 메모리 중앙값은 AOT 캐시가 기본 CDS보다 33.76 MiB 컸다. `memory.current`에는 프로세스 외의 파일 캐시와 커널 메모리도 포함된다. 이 자료는 Ready 직후 한 시점의 값이며, 요청 이후나 장시간 운영 중의 메모리 사용량은 보여 주지 않는다.
