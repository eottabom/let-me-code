## spring-boot-startup

Spring Boot 애플리케이션이 Started, Ready 시점에 무엇이 끝났고, Ready 뒤 첫 요청에 어떤 비용이 남는지 로컬에서 측정하는 예제입니다.
시작 이벤트, DispatcherServlet, lazy 빈, 커넥션 풀, 클래스 로딩, JIT 컴파일을 실험마다 나눠 보고, 실험마다 애플리케이션을 10번 새로 띄워 중앙값을 냅니다.

- 블로그: [Spring Boot 는 Ready 뒤에도 첫 요청 비용이 남는다 - 시작 과정과 JVM 으로 따라가기](https://eottabom.github.io/post/spring-boot-when-ready/)

### 실행 환경

| 항목 | 값 |
| --- | --- |
| JDK | Azul Zulu 25.0.2 (`JAVA_HOME` 으로 지정) |
| 애플리케이션 | Spring Boot 4.1.2 (Spring Framework 7.0.10, Tomcat 11.0.27), Actuator |
| DB | MySQL 8.4 (Docker, localhost:13306), HikariCP 7.0.2, Hibernate 7.4.13 |
| 부하 | k6 v2.3.0 (맥에 직접 설치, 08 에서만 사용) |

필요한 도구: JDK 25, Docker, Python 3, jq, k6

### 구성

```
spring-boot-startup/
├── app/                                  ← Spring Boot 테스트 애플리케이션
│   └── src/main/
│       ├── java/.../startup/
│       │   ├── StartupApplication.java    ← BufferingApplicationStartup, StartupTimeline 등록
│       │   ├── StartupTimeline.java       ← 시작 이벤트를 JVM 시작 기준 경과 시간과 함께 [timeline] 으로 출력
│       │   ├── RequestTimingFilter.java   ← 요청마다 순번과 서버 처리 시간을 [request] 로 출력 (LOG_REQUESTS=false 로 끔)
│       │   ├── SampleController.java      ← /hello, /users/{id}(MySQL), /external(로컬 스텁 서버)
│       │   └── SlowRunner.java            ← RUNNER_DELAY_SECONDS 만큼 걸리는 ApplicationRunner
│       └── resources/
│           ├── application.yml                          ← 기본은 JDBC 만, JPA 자동 설정은 꺼 둠
│           ├── application-jpa.yml                      ← JPA 를 켬
│           ├── application-jpa-no-boot-connection.yml   ← 시작할 때 DB 에 연결하는 두 곳을 끈 JPA
│           └── application-lazy.yml                     ← lazy-initialization 을 켬
├── run/
│   ├── 00-setup.sh               ← MySQL 컨테이너, 스텁 서버, bootJar
│   ├── 01 ~ 08                   ← 실험 스크립트
│   ├── lib.sh                    ← 앱 시작, Ready 대기, 종료, 로그에서 개인 경로 지우기
│   ├── analyze.py                ← 로그와 기록 분석 (아래 하위 명령)
│   ├── load.js                   ← k6 부하 (VU 4개, 10초, 구간별 응답 시간)
│   └── stub/stub.json            ← /external 이 부르는 스텁 응답
└── results/
```

실험 스크립트는 `run/analyze.py` 의 하위 명령으로 결과를 정리합니다.

| 하위 명령 | 하는 일 | 쓰는 실험 |
| --- | --- | --- |
| `stats` | 반복 실행 결과를 지표별 중앙값, 최솟값, 최댓값으로 묶음 | 01 \~ 08 |
| `requests` | 요청 순번 구간(1번째, 2\~10번째, 11번째 이후)별 응답 시간 | 04, 05, 07 |
| `jvm-windows` | 클래스 로딩, JIT 컴파일 로그를 Ready 와 요청 기준 구간으로 나눔 | 06 |
| `jfr-phases` | JFR 기록에서 구간별 CPU, 컴파일러 스레드 CPU, 컴파일 수 | 08 |
| `k6-summary` | k6 요약을 부하 시작 시각과 구간별 처리량, 응답 시간으로 바꿈 | 08 |

### 실행

```bash
export JAVA_HOME=<Zulu 25 경로>

# 준비. MySQL 컨테이너와 스텁 서버를 띄우고 bootJar 를 만든다.
bash spring-boot-startup/run/00-setup.sh

# 실험 실행 (예시). 반복 횟수는 REPEAT 로 바꿀 수 있다 (기본 10, 버리는 실행 1번은 따로).
bash spring-boot-startup/run/02-events.sh
REPEAT=3 bash spring-boot-startup/run/07-first-vs-repeat.sh
```

| 스크립트 | 확인하는 것 | 블로그 섹션 |
| --- | --- | --- |
| `01-startup-steps.sh` | `/actuator/startup` 의 단계별 소요 시간 | 단계별 소요 시간 |
| `02-events.sh` | 시작 이벤트 순서와 Liveness, Readiness 변화 (Runner 2초) | 이벤트 순서 |
| `03-port-before-ready.sh` | 포트는 열렸지만 readiness 가 503 인 구간 (Runner 5초) | readiness 가 503 인데 요청은 왜 처리될까? |
| `04-deferred-init.sh` | 기본값, load-on-startup=1, lazy-initialization 의 DispatcherServlet 초기화와 첫 `/hello` | DispatcherServlet, lazy-initialization |
| `05-connection-pool.sh` | JDBC, JPA 기본 설정, ddl-auto 를 지정하고 메타데이터 조회를 끈 JPA 에서 Hikari 풀이 시작되는 시점과 첫 `/users/1` | 커넥션 풀 |
| `06-classload-jit.sh` | readiness 확인 후, 확인 없이 첫 `/hello` 를 보냈을 때 구간별 클래스 로딩과 컴파일 수 | 클래스 로딩, JIT 컴파일 |
| `07-first-vs-repeat.sh` | API 마다 새로 띄워 1번째, 2\~10번째, 11\~200번째 응답 시간 | 첫 요청과 반복 요청 |
| `08-cpu-jit.sh` | JFR 로 기록한 구간별 애플리케이션 CPU, 컴파일러 스레드 CPU, 컴파일 수와 k6 응답 시간 | Ready 직후 요청이 몰릴 때의 CPU 와 JIT 컴파일 |

### 결과

- `results/2026-11-07-boot-4.1.2-zulu-25.0.2/` 에 블로그에 실은 실행의 결과가 있습니다.
- 실험을 다시 실행하면 출력이 `results/latest/` 에 남습니다. 이 폴더는 git 에 올라가지 않습니다.
- `<실험>.txt` 는 실행 출력과 요약, `<실험>.metrics.tsv` 는 실행마다 모은 값, `<실험>.*.first.*` 는 첫 실행의 앱 로그와 원본 기록입니다.
- 앱 로그와 클래스 로딩 로그에서 개인 경로와 사용자 이름은 지웠고, 경로가 들어간 애플리케이션 시작 줄 하나를 뺐습니다. 나머지는 원본 그대로입니다.

| 블로그의 값 | 결과 파일 |
| --- | --- |
| refresh 1,348ms, 설정 클래스 분석 479ms, 빈 354개 | `01-startup-steps.txt` |
| 이벤트별 JVM 시작 기준 시간, Started 2,030ms, Ready 4,079ms | `02-events.txt` |
| 약 2.4초에 포트 열림, 약 7.3초에 readiness 200 | `03-port-before-ready.txt` |
| DispatcherServlet 이 readiness 200 약 150ms 전에 초기화, 첫 `/hello` 기본값 5.4ms, lazy 109.1ms | `04-deferred-init.txt`, `04-deferred-init.*.first.app.txt` |
| 첫 `/users/1` JDBC 205.9ms, JPA 기본 설정 16.8ms, ddl-auto 지정, 메타데이터 조회 끈 JPA 190.1ms | `05-connection-pool.txt`, `05-connection-pool.*.first.app.txt` |
| 첫 HTTP 요청이 클래스 약 550개 로딩, 첫 `/hello` 6.3ms 와 58.0ms | `06-classload-jit.txt` |
| C1 에서 C2 로 넘어간 Spring 메서드 예시 | `06-classload-jit.readiness-확인-후.first.compile.txt` |
| `/users/1` 첫 요청 206.4ms 와 순번별 값, API 별 1번째, 2\~10번째, 11\~200번째 | `07-first-vs-repeat.txt`, `07-first-vs-repeat.series.tsv` |
| 요청 0~1초 애플리케이션 CPU 코어 3.7개, 컴파일러 스레드 코어 1.6개, 처리량 초당 1,959건 | `08-cpu-jit.txt`, `08-cpu-jit.first.timeline.tsv` |

### CDS 비교

`11-cds.sh` 는 같은 앱을 추출한 형태로 실행하면서 CDS 끔, JDK 기본 CDS, 애플리케이션 클래스 CDS 를 비교한다. 먼저 `spring.context.exit=onRefresh` 로 동적 CDS 아카이브를 만들고 실제 로딩을 확인한 다음, 각 모드를 한 번씩 버리고 기본 5회씩 번갈아 측정한다. 아래 명령은 10회씩 측정한다. Ready 와 첫 `/hello`, 반복 `/hello` 의 서버 처리 시간을 기록한다.

```bash
CDS_REPEAT=10 bash spring-boot-startup/run/11-cds.sh
```

2026-12-04 재측정의 원자료와 해석은 `results/2026-12-04-cds/` 에, 앞선 5회 기록은 `results/2026-12-03-cds/` 에 있다. 재측정에서 AppCDS 는 Ready 시간을 줄였고 첫 `/hello` 시간은 기본 CDS 와 거의 같았다. 이 실험은 CDS 의 효과를 분리하기 위한 것으로, JDK 25 의 새 배포 환경에서는 Spring Boot 문서가 AOT 캐시를 권장한다. 추출본과 CDS 아카이브는 `results/latest/` 에만 두며 Git 에 포함하지 않는다.

#### Docker 로 AppCDS 실행

`Dockerfile.cds` 는 JAR 을 추출한 뒤 이미지 빌드의 `RUN` 단계에서 앱을 한 번 시작해 `application.jsa` 를 만든다. 컨테이너가 시작되면 `ENTRYPOINT` 에서 이 파일을 읽는다. 아래 명령은 저장소 루트에서 실행한다.

```bash
./gradlew :spring-boot-startup:app:bootJar
docker build -f spring-boot-startup/Dockerfile.cds \
  -t spring-boot-startup-cds:local spring-boot-startup/app/build/libs
docker run --rm --name spring-boot-startup-cds -p 18081:8080 spring-boot-startup-cds:local
```

다른 터미널에서 `curl http://localhost:18081/hello` 로 요청할 수 있다. 컨테이너 시작 로그에 `Opened shared archive file application.jsa` 가 찍히고, 뒤이어 `Unable to use shared archive` 가 나오지 않는지 확인한다. 이 Docker 예시는 동작 확인용이며, 위의 CDS 비교 수치는 macOS 에서 `11-cds.sh` 로 측정한 값이다.

### JVM AOT 캐시 비교

`12-jvm-aot-cache.sh` 는 같은 추출본으로 JDK 기본 CDS, AppCDS, JVM AOT 캐시를 비교한다. JDK 25 에서 `application.aot` 파일을 만든 뒤 실제로 읽히는지 확인하고, 각 조건의 첫 실행을 집계에서 뺀 다음 기본 10회씩 번갈아 측정한다. Ready 와 첫 `/hello` 요청, 반복 `/hello` 요청의 서버와 클라이언트 시간을 기록한다.

```bash
AOT_CACHE_REPEAT=10 bash spring-boot-startup/run/12-jvm-aot-cache.sh
```

결과는 `results/latest/12-jvm-aot-cache.txt` 와 `12-jvm-aot-cache.metrics.tsv` 에 남는다. 캐시 생성과 사용 여부 확인 로그도 같은 폴더에 남는다. 측정 전에 실제 측정과 같은 옵션으로 캐시를 읽는지 확인한다. JVM 기본 설정에서는 캐시를 읽지 못해도 앱이 계속 실행될 수 있으므로, 확인 로그를 함께 봐야 한다.

2026-12-05 측정의 원자료와 요약은 `results/2026-12-05-jvm-aot-cache/` 에 보관한다. JVM AOT 캐시는 Ready 중앙값이 AppCDS 보다 짧았고, 첫 `/hello` 서버 처리 시간은 비슷했다. 이 수치는 같은 추출본으로 세 조건을 비교한 결과이며, 앞선 CDS 글의 별도 측정값과 절대 시간을 직접 비교하지 않는다.

Ready 직후 메모리는 Docker 컨테이너에 1 GiB 제한을 걸고 따로 비교했다. `14-jvm-aot-docker-memory.sh` 는 훈련과 측정 실행 모두에 동일한 힙 옵션을 적용한다. 시작 힙과 최대 힙은 컨테이너 제한의 70%로 맞추고, 각 조건을 10회씩 번갈아 실행해 Ready 직후 프로세스와 컨테이너 전체 메모리를 기록한다. 1 GiB 와 70%는 이번 테스트 조건이다. 원자료와 측정 범위는 `results/2026-12-08-jvm-aot-docker-memory/` 에 있다.

```bash
MEMORY_REPEAT=10 bash spring-boot-startup/run/14-jvm-aot-docker-memory.sh
```

`Dockerfile.aot-cache` 는 추출한 JAR 로 이미지 빌드 중 `application.aot` 를 만들고, 컨테이너가 시작될 때 캐시를 읽는다. 아래 명령은 `spring-boot-startup/app` 디렉터리에서 실행한다.

```bash
../../gradlew bootJar
docker build -f ../Dockerfile.aot-cache \
  -t spring-boot-startup-aot-cache:local build/libs
docker run --rm --name spring-boot-startup-aot-cache -p 18082:8080 spring-boot-startup-aot-cache:local
```

다른 터미널에서 `curl http://localhost:18082/hello` 로 요청할 수 있다. 컨테이너 시작 로그의 `Opened AOT cache application.aot` 로 캐시가 실제로 사용됐는지 확인한다. 이미지 빌드 중 실행하는 앱이 DB 나 Redis 에 연결한다면, 캐시 생성 단계에서 그 의존성이 필요할 수 있다.

Buildpacks 를 쓴다면 Spring Boot Gradle 플러그인에 JDK 25 와 AOT 캐시 생성 옵션을 전달한다. Dockerfile 없이 이미지 빌드 중 캐시를 만들고 실행 옵션을 설정한다.

```bash
../../gradlew bootBuildImage \
  --imageName=spring-boot-startup-aot-cache:buildpack \
  --environment BP_JVM_VERSION=25 \
  --environment BP_JVM_AOTCACHE_ENABLED=true
docker run --rm --name spring-boot-startup-aot-buildpack \
  -p 18083:8080 spring-boot-startup-aot-cache:buildpack
```

Buildpacks 빌드 로그에서 `onRefresh` 기록 실행, `application.aot` 생성, Spring AOT 비활성화를 확인했다. 생성된 이미지는 JVM AOT 캐시 실행 옵션을 자동으로 넣었고 `/hello` 요청에 정상 응답했다. 앱을 업데이트하면 이미지를 다시 빌드해 해당 앱의 캐시를 새로 만들어야 한다. 빌드 중 외부 서비스에 연결해야 하는 앱이라면 기록 실행용 설정을 따로 준비한다. 이 이미지는 동작 확인용이며, 위 Ready 측정값은 macOS 의 별도 실행 결과다.

- [Spring Boot 4.1 - AOT Cache](https://docs.spring.io/spring-boot/4.1/reference/packaging/aot-cache.html)
- [Spring Boot 4.1 - Buildpacks 로 AOT 캐시 만들기](https://docs.spring.io/spring-boot/4.1/how-to/aot-cache.html)
- [Spring Boot 4.1 - Gradle 이미지 빌드 옵션](https://docs.spring.io/spring-boot/4.1/gradle-plugin/packaging-oci-image.html)
- [Java SE 25 - Ahead-of-Time Cache](https://docs.oracle.com/en/java/javase/25/docs/specs/man/java.html#ahead-of-time-cache)

### Spring AOT 와 CRaC 비교

`app/build.gradle` 의 `org.springframework.boot.aot` 플러그인은 AOT 초기화 코드를 JAR 에 포함한다. `09-spring-aot.sh` 는 같은 JAR 을 일반 모드와 `spring.aot.enabled=true` 모드로 번갈아 띄워, Started, Ready, 각 API 의 첫 요청과 반복 요청 시간을 비교한다. MySQL 은 `00-setup.sh` 로 준비하고, 외부 API 스텁은 비교 스크립트가 실행하는 동안 직접 띄운다.

```bash
bash spring-boot-startup/run/00-setup.sh
REPEAT=5 bash spring-boot-startup/run/09-spring-aot.sh
```

`10-crac.sh` 는 Linux ARM64 의 Azul Zulu 25 CRaC 이미지를 사용한다. Spring 컨텍스트가 새로고침된 시점에 checkpoint 를 만든 뒤, 같은 이미지에서 일반 시작과 복원 시작을 번갈아 비교한다. 측정한 Ready 시간에는 `docker run` 과 호스트에서 readiness 200 을 확인하기까지의 시간이 들어간다. 첫 `/hello` 와 `/users/1` 은 Ready 뒤에 따로 요청한다.

```bash
CRAC_REPEAT=3 bash spring-boot-startup/run/10-crac.sh
```

두 스크립트의 요약과 원본은 `spring-boot-startup/results/latest/` 에 남으며 Git 에는 포함되지 않는다. CRaC 의 `onRefresh` checkpoint 는 첫 HTTP 요청이나 DB 연결을 예열한 스냅샷이 아니므로, 복원 후 첫 요청 비용은 따로 해석해야 한다. checkpoint 파일에는 JVM 이 본 설정과 데이터가 담길 수 있어서 실제 서비스의 비밀값을 넣은 채 공유하면 안 된다. CRaC 의 일반 시작과 복원 시작은 모두 컨테이너 안의 Zulu 25.0.5.1 로 측정하며, macOS 의 Temurin 25.0.4.1 로 잰 AOT 수치와 직접 비교하지 않는다. x64 환경에서는 `Dockerfile.crac` 의 ARM64 이미지 태그를 해당 아키텍처의 CRaC 태그로 바꿔야 한다.

2026-12-02 실행의 지표별 원본과 요약은 `results/2026-12-02-aot-crac/` 에 보관한다. 이 실행에서 Spring AOT 는 Ready 중앙값을 2,041ms 에서 1,705ms 로 줄였지만 첫 `/hello` 시간은 4.42ms 와 5.01ms 였다. 별도의 Linux 컨테이너 실험에서 CRaC 복원의 Ready 중앙값은 916ms, 일반 시작은 3,623ms 였고, 첫 DB 요청은 복원 후에도 300ms 안팎으로 남았다. 각 수치는 해당 환경과 반복 횟수에 한정된다.

- [Spring Boot 4.1 - JVM 에서 Spring AOT 실행](https://docs.spring.io/spring-boot/4.1/reference/packaging/aot.html)
- [Spring Framework 7.0 - JVM Checkpoint Restore](https://docs.spring.io/spring/reference/7.0/integration/checkpoint-restore.html)
- [Azul - Docker 에서 CRaC 실행](https://docs.azul.com/crac/deployment/docker-container.html)

### 주의

- 같은 설정이어도 Started 시간이 실행마다 1.6초에서 2.1초 사이로 달라집니다. 실험끼리 수치가 조금씩 다른 것은 이 때문입니다.
- 응답 시간은 가장 바깥 서블릿 필터에서 잰 서버 안의 시간이고, 이 측정용 필터를 처음 실행하는 비용도 함께 들어 있습니다. 08 의 응답 시간은 k6 에서 잰 값입니다.
- 08 에서 Docker 로 띄운 k6 는 컨테이너에서 맥으로 가는 네트워크 경로가 흔들려서, 첫 몇 초를 비교할 수 없었습니다. 맥에 직접 설치한 k6 를 씁니다.
- 앱은 8080 포트를 씁니다. 다른 앱이 8080 을 쓰고 있으면 실험이 바로 멈춥니다.

### 정리

```bash
docker rm -f startup-mysql
kill "$(cat spring-boot-startup/run/.stub.pid)"
```
