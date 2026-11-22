## jvm-jit

같은 코드를 반복해서 부를 때 HotSpot 이 언제 어느 단계로 컴파일하는지 컴파일 로그로 확인하는 예제입니다.
실험마다 JVM 을 새로 띄우고, JMH 는 쓰지 않습니다.

### 실행

```bash
export JVM_JAVA_HOME=<Zulu 25 경로>

./gradlew :jvm-jit:run --args='all'
./gradlew :jvm-jit:run --args='modes' -Prepeat=3
```

| 실험 | 확인하는 것 |
| --- | --- |
| `overview` | 글 첫 그림의 흐름 (호출 수에 따른 컴파일, Square 가 들어올 때 deoptimization) |
| `flags` | Tier 전환, inlining 플래그 기본값 |
| `tier-transition` | 세 메서드가 Tier 1, 3, 4 로 컴파일되는 호출 수 |
| `osr` | 루프가 OSR 로 Tier 3, 4 컴파일되는 반복 수 |
| `inlining` | C1, C2 가 크기가 다른 세 메서드를 합치는지 |
| `deopt` | 다른 타입이 들어올 때의 deoptimization 과 그 이유 |
| `modes` | 실행 모드 4가지의 호출 시간과 빨라지기 시작한 호출 |
| `tiered-events` | 기본 설정에서 메서드 전체의 Tier 4 요청이 늦어지는 이유 |

### 결과

- `results/2026-11-17-zulu-25.0.2/` 블로그에 실은 실행 결과 (Azul Zulu 25.0.2, macOS aarch64)
- 다시 실행하면 `results/latest/` 에 남고, git 에는 올리지 않습니다.

### 주의

- tier-transition, osr, overview 는 표시 줄마다 2ms 멈춰 로그 시점을 맞추고, 시점은 표시 단위(100번, OSR 은 5,000번)로만 읽습니다.
- 시간은 System.nanoTime 해상도(약 41.7ns)보다 크게 읽어야 합니다.
