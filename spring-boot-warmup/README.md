## spring-boot-warmup

Spring Boot 가 Ready 가 된 뒤에도 첫 요청이 느린 것을, Ready 전에 의존성마다 조회 API 를 불러 두는 Warm-up 으로 얼마나 줄일 수 있는지 확인하는 예제입니다.
실험마다 앱을 새로 띄우고, 로컬 실험은 MySQL, Redis 를 Testcontainers 로, 배포 실험은 kind 클러스터를 씁니다.

### 실행

Docker 와 k6 가 필요하고, 배포 실험에는 kind, kubectl 도 필요합니다.

```bash
export APP_JAVA_HOME=<Zulu 25 경로>

./gradlew :spring-boot-warmup:experiment:run --args='first-request'
./gradlew :spring-boot-warmup:experiment:run --args='burst' -Prepeat=3
./gradlew :spring-boot-warmup:experiment:run --args='rolling-update' -Prepeat=5
./gradlew :spring-boot-warmup:experiment:run --args='blue-green' -Prepeat=5
```

| 실험 | 확인하는 것 |
| --- | --- |
| `first-request` | Warm-up 없음, HTTP 1번, HTTP 1,000번, 의존성 직접 1번에서 API 별 첫 요청과 반복 요청 시간, Ready 까지 걸린 시간 |
| `burst` | Ready 뒤 요청이 몰릴 때 Warm-up 반복 횟수(0, 1, 100, 1,000)별 처리량과 최대 응답 시간 |
| `rolling-update` | kind 에서 초당 600건을 보내며 Rolling Update 할 때 배포 중 p99, 최대 응답 시간, 실패 |
| `blue-green` | 같은 부하에서 Service selector 를 바꿔 한 번에 넘길 때 전환 뒤 응답 시간 |

### 구성

- `app/`: 실험 대상 앱. `/hello`, DB 를 조회하는 `/users/1`, Redis 를 조회하는 `/products/1`, 다른 서비스를 부르는 `/external` 과 `WarmupRunner`
- `experiment/`: 앱을 띄우고 측정하는 Java 러너
- `k6/`: 러너가 쓰는 k6 부하 스크립트
- `k8s/`: kind 클러스터와 배포 매니페스트

### 결과

- `results/2026-11-23-boot-4.1.2-zulu-25.0.2/` 블로그에 실은 실행 결과 (Azul Zulu 25.0.2, macOS aarch64)
- 다시 실행하면 `results/latest/` 에 남고, git 에는 올리지 않습니다.
