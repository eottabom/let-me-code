# Spring AOT Ready 직후 메모리

같은 Spring AOT 생성 코드 포함 JAR(SHA-256 `37b2b8f02f43a246ad45e8c95396ec3179e1f4d841b45a36e2de2cdc93edbab4`)을 일반 방식과 `-Dspring.aot.enabled=true` 방식으로 실행했다. 스크립트는 `spring-boot-startup/run/15-spring-aot-docker-memory.sh`다.

- 환경: Docker Desktop의 Linux ARM64 컨테이너, Temurin JDK 25.0.4+7, 1 GiB 메모리 제한, 네트워크 비활성화
- 힙: 두 방식 모두 `-XX:InitialRAMPercentage=70 -XX:MaxRAMPercentage=70` (시작·최대 힙 752,877,568바이트)
- 집계: 조건별 첫 1회 실행을 제외하고 10회씩 번갈아 실행, 중앙값
- 시점: `ApplicationReadyEvent` 로그 0.5초 뒤, 요청을 보내기 전
- 지표: `/proc/1/status`의 `VmRSS`는 프로세스 물리 메모리, cgroup v2의 `memory.current`는 파일 캐시 등을 포함한 컨테이너 전체 메모리

| 지표 | 일반 실행 | Spring AOT 실행 |
| --- | ---: | ---: |
| 프로세스 메모리 중앙값 | 390.87 MiB | 361.59 MiB |
| 프로세스 메모리 범위 | 379.83~396.62 MiB | 349.04~376.92 MiB |
| 컨테이너 전체 메모리 중앙값 | 396.08 MiB | 366.64 MiB |
| 컨테이너 전체 메모리 범위 | 385.22~402.03 MiB | 354.14~382.09 MiB |
| 프로세스 할당 영역(`anon`) 중앙값 | 368.69 MiB | 339.41 MiB |
| `anon` 범위 | 357.64~374.49 MiB | 326.85~354.73 MiB |
| 파일 캐시(`file`) 중앙값 | 24.09 MiB | 23.89 MiB |
| `file` 범위 | 23.98~24.22 MiB | 23.72~23.97 MiB |

이번 10회 재측정에서 프로세스와 컨테이너 전체 메모리, `anon`의 범위는 두 조건 사이에 겹치지 않았다. `file` 중앙값은 0.20 MiB 차이여서 전체 차이를 설명하지 못한다. 단일 앱의 Ready 직후 한 시점만 측정했으며, 요청 이후 메모리와 최대 사용량은 포함하지 않는다. 1 GiB와 70%는 비교용 조건이지 운영 권장값이 아니다.

원자료는 `metrics.tsv`, 실행 및 JVM 힙 확인 로그는 `summary.txt`에 있다.

## JVM 내부 영역

`run/16-spring-aot-nmt.sh`로 JVM 메모리 추적 기능을 켜고 방식별 3회씩 추가 측정했다. 같은 JAR, 1 GiB 제한, 시작·최대 힙 70%, Ready 로그 0.5초 뒤라는 조건을 유지했다. 진단 명령을 사용하기 위해 이 실행에는 JRE 대신 Temurin JDK 25 이미지를 썼다. 아래는 3회 중앙값이며 위 10회 측정과 직접 합산하지 않는다.

| 지표 | 일반 실행 | Spring AOT 실행 |
| --- | ---: | ---: |
| 사용 중인 힙 | 97.22 MiB | 84.09 MiB |
| 클래스 메타데이터 committed | 35.56 MiB | 34.19 MiB |
| 클래스 공간 committed | 5.75 MiB | 5.62 MiB |
| 코드 영역 committed | 20.37 MiB | 16.99 MiB |

힙 사용량은 `jcmd 1 GC.heap_info`의 DefNew와 Tenured 사용량을 합했다. 나머지는 `jcmd 1 VM.native_memory summary`의 Metadata, Class space, Code committed 값이다. JVM 메모리 추적은 JVM 내부 할당만 보여 주며, 진단 기능 자체에도 비용이 있다. Arena Chunk 등 일부 영역은 실행마다 크게 달라져 세 영역의 차이로 프로세스 메모리 차이 전체를 설명할 수 없다. 원본은 `nmt/`에 있다.
