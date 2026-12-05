# CDS 재측정 결과

## 환경과 방법

- macOS ARM64, Temurin 25.0.4.1, Spring Boot 4.1.2
- 같은 `bootJar` 를 한 번 추출해 CDS 끔, JDK 기본 CDS, 앱 클래스 CDS 에 사용
- `spring.context.exit=onRefresh` 로 앱 아카이브 생성, 첫 HTTP 요청은 훈련 실행에 포함하지 않음
- 각 모드를 한 번씩 실행해 버린 뒤, 순서를 바꿔 가며 각 10회 새 프로세스로 실행
- Ready 뒤 0.5초를 기다리고 `/hello` 를 200회 호출
- Started 와 Ready 는 JVM 시작 기준 로그, 요청 시간은 가장 바깥 서블릿 필터의 서버 처리 시간

## 관찰

| 조건 | Ready 중앙값 | 첫 `/hello` 중앙값 | 11~200번째 `/hello` 중앙값 |
| --- | ---: | ---: | ---: |
| CDS 끔 | 1,780ms | 4.46ms | 0.36ms |
| JDK 기본 CDS | 1,736.5ms | 4.57ms | 0.36ms |
| 앱 클래스 CDS | 1,151.5ms | 4.61ms | 0.38ms |

앱 클래스 CDS 의 Ready 중앙값은 기본 CDS 보다 585ms 짧았다. 기본 CDS 와 CDS 끔의 차이는 43.5ms 였다. 이전 5회 기록의 첫 요청 중앙값은 기본 CDS 5.40ms, 앱 클래스 CDS 7.96ms 였지만, 이번 10회 기록은 4.57ms 와 4.61ms 로 거의 같았다. 첫 요청이 AppCDS 때문에 느려졌다는 근거로 이전 기록을 사용할 수 없다.

이 실행에서 만든 `application.jsa` 는 46,415,872바이트(44.3 MiB)였다. 시작 시간 개선과 별개로 배포 이미지에 이 파일을 포함해야 한다.

성능 측정과 별도로 `-Xlog:class+load` 를 켜고 onRefresh 까지 실행했다. 아카이브에서 읽힌 클래스 로그는 기본 CDS 1,435개, 앱 클래스 CDS 8,831개였다. 앱 아카이브 출처로 표시된 예시에는 `SpringApplication`, `DispatcherServlet`, `SampleController`, `SampleController$HelloResponse` 가 있다. 컨트롤러와 응답 타입은 첫 HTTP 요청을 보내지 않아도 Spring 이 시작 중에 로딩했다. 이 로그는 아카이브 사용을 보여 주지만, 585ms 중 어느 작업의 시간이 줄었는지는 알려 주지 않는다.

CPU 부하를 고정하지 않은 한 머신의 결과이며, 첫 요청의 실행별 시간에는 차이가 있다. 클래스 로딩과 JIT 의 첫 요청 구간별 시간을 따로 재지 않아, 두 CDS 조건의 첫 요청 차이에 원인을 붙이지 않았다.

## 파일

- `11-cds.metrics.tsv`: 각 실행의 원자료
- `11-cds.txt`: 지표별 개수, 중앙값, 최소, 최대
