---
paths:
  - "src/main/java/**/*{Properties,Config,Scheduler,Worker}.java"
  - "src/main/resources/application*.yml"
  - "src/test/resources/config/application*.yml"
---

# 설정값

## 1. 핵심 규칙
1. 환경이나 운영 중에 바뀔 수 있는 값은 yml에 둔다. 바꾸면 코드도 함께 바꿔야 하는 값(벡터 차원, 인덱스 이름)은 상수로 둔다.
2. 접두사마다 `@ConfigurationProperties` record를 하나 만들고 필요한 Bean이 함께 주입받는다. 모든 설정을 한 클래스에 모으지 않는다.
3. 키 문자열은 yml과 그 record에만 둔다. `@ConditionalOnProperty`의 조건과, 설정이 잘못돼 시작을 막을 때 고칠 키를 알리는 오류 문구는 예외다. 운영 코드(`src/main/java`)에서 `@Value`를 쓰지 않는다.

| 상황 | 방식 | 이유 |
|---|---|---|
| 외부 연동, 기능별 설정(Ollama, 색인, 채팅) | `@ConfigurationProperties` record를 명시적으로 등록 | 접두사로 묶이고, 바뀌지 않고, 테스트에서 직접 만들 수 있다 |
| 필수값과 범위를 확인해야 하는 설정 | 위 방식 + `@Validated` | 누락과 오타를 시작할 때 막는다 |
| Bean을 만들지 정하는 조건 | `@ConditionalOnProperty` | 조건은 record를 주입받을 수 없다. 키를 적어도 된다 |
| 값 하나만 읽는 단발성 스크립트 | `@Value`나 환경 변수 | 클래스를 만들 이득이 적다. 운영 코드에는 해당하지 않는다 |
| 레거시 바인딩, 실행 중에 바뀌거나 DB에서 읽는 설정 | 지금은 해당 없음 | 필요해지면 따로 정한다 |

## 2. 값을 둘 파일

| 값 | 위치 |
|---|---|
| 모든 환경에서 같다 | `application.yml` |
| 환경마다 다르다 | `application-local.yml`과 `application-prod.yml`에 각각. 공통 파일에는 두지 않는다. 한쪽에서 빠뜨리면 공통 값으로 조용히 실행되기 때문이다 |
| 실행하는 곳마다 다르다(주소, 경로) | yml에서 환경 변수로 받는다. local에만 기본값을 둔다: `${OLLAMA_EMBEDDING_URL:http://localhost:11434}` |
| 비밀값 | 기본값 없이 환경 변수로만 받는다: `${DB_PASSWORD}`. 값은 `.env`(커밋하지 않음)에, 이름만 `.env.example`에 쓴다 |

같은 키는 환경 변수, 프로파일 yml, `application.yml` 순서로 앞의 것이 이긴다. 같은 접두사의 키는 파일이 달라도 합쳐져 record 하나로 들어온다. 목록은 합치지 않고 통째로 바뀐다.

## 3. 객체로 받는 방법

### 3.1 접두사 하나

```yaml
# application-local.yml (prod는 4000)
easy-policy:
  chat:
    context-tokens: 2500
```

```java
@Validated
@ConfigurationProperties("easy-policy.chat")
public record ChatProperties(@Positive int contextTokens) {
}

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ChatProperties.class) // 등록은 접두사마다 한 곳에서
public class ChatConfig {
    // Clock Bean 생략
}

@Component
@RequiredArgsConstructor
public class ContextBuilder {
    private final ChatProperties properties; // properties.contextTokens()
}
```

```java
// 나쁜 예: 키가 쓰는 곳마다 흩어진다
public PostFileStorage(@Value("${easy-policy.storage.path}") Path root) {
```

`context-tokens`는 `contextTokens`로 들어온다. 시간은 `Duration`(`5m`), 경로는 `Path`로 받는다. 생성자가 하나인 record에는 `@ConstructorBinding`이 필요 없다.

등록은 그 도메인의 설정 클래스에 한다. 설정 클래스가 없으면 그 설정을 쓰는 Bean 클래스 하나에 붙인다.

### 3.2 앞부분이 같고 뒷부분이 다를 때: 객체 안의 객체

예시다. `queue`는 아직 없다.

```yaml
easy-policy:
  chat:
    context-tokens: 2500
    queue:
      capacity: 5
      wait-timeout: 5m
```

```java
@Validated
@ConfigurationProperties("easy-policy.chat")
public record ChatProperties(@Positive int contextTokens, @NotNull @Valid Queue queue) {

    public record Queue(@Positive int capacity, @NotNull Duration waitTimeout) {
    }
}

properties.queue().waitTimeout()
```

**묶을지 나눌지:** 같은 도메인이 함께 쓰면 중첩으로 묶고, 쓰는 곳이 다르면 접두사를 나눠 record를 따로 둔다. 중첩 record에는 `@ConfigurationProperties`를 붙이지 않는다.

`easy-policy.ai.embedding`과 `easy-policy.ai.chat`은 앞부분이 같지만 나눈다. 쓰는 어댑터가 다르고, 묶으면 임베딩만 필요한 곳도 답변 모델 설정을 받아야 한다.

```java
@ConfigurationProperties("easy-policy.ai.embedding")
public record EmbeddingProperties(String baseUrl, String model, String digest, Duration timeout) {
}

// 예시. 이름은 ChatProperties(easy-policy.chat)와 구별한다
@ConfigurationProperties("easy-policy.ai.chat")
public record ChatModelProperties(String baseUrl, String model, int numCtx, int numPredict, Duration timeout) {
}
```

### 3.3 구성이 같은 묶음이 여럿일 때

예시다. 이름이 정해져 있으면 같은 타입을 필드로 다시 쓰고, 정해져 있지 않으면 `Map`으로 받는다.

```yaml
easy-policy:
  retry:
    embedding: { max: 3, delay: 1s }
    search: { max: 2, delay: 500ms }
```

```java
public record Retry(@PositiveOrZero int max, @NotNull Duration delay) {
}

// 이름이 정해져 있다: properties.embedding().max()
@Validated
@ConfigurationProperties("easy-policy.retry")
public record RetryProperties(@NotNull @Valid Retry embedding, @NotNull @Valid Retry search) {
}

// 이름이 늘어날 수 있다: properties.targets().get("embedding"). yml은 retry.targets 아래에 둔다
public record RetryProperties(@NotEmpty Map<String, @Valid Retry> targets) {
}
```

없는 이름을 꺼내면 null이므로, 이름을 코드에 적게 되면 `Map` 대신 필드로 둔다.

### 3.4 목록

예시다. 쉼표로 이은 환경 변수도 목록으로 들어온다.

```yaml
easy-policy:
  chat:
    allowed-origins: ${CHAT_ALLOWED_ORIGINS:http://localhost:5173}
```

```java
public record ChatProperties(@NotNull List<@NotBlank String> allowedOrigins) {
}

registry.addMapping("/api/chat/query").allowedOrigins(properties.allowedOrigins().toArray(String[]::new));
```

항목이 객체면 `List<@Valid T>`로 받는다.

### 3.5 주기 실행

`@Scheduled(fixedDelayString = "${...}")` 대신 record 값으로 등록한다. 실행 여부도 record 값으로 확인한다.

```java
@Component
@RequiredArgsConstructor
public class IndexingScheduler implements SchedulingConfigurer {

    private final IndexingWorker indexingWorker;
    private final IndexingProperties properties;

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        if (!properties.enabled()) {
            return;
        }
        registrar.addFixedDelayTask(this::runPending, properties.pollDelay());
        registrar.addFixedDelayTask(this::heartbeat, properties.heartbeat());
    }

    void runPending() {
        indexingWorker.runPending();
    }

    void heartbeat() {
        indexingWorker.heartbeat();
    }
}
```

record로 바꾸면 오히려 복잡해지는 곳은 키를 남기고 이유를 주석으로 쓴다.

## 4. 값 검사

| 검사 | 방법 |
|---|---|
| 필수값, 범위 | record에 `@Validated`, 필드에 `@NotNull`, `@NotBlank`, `@Positive` |
| 중첩 객체 | `@NotNull @Valid`. `@Valid`가 없으면 안쪽을 검사하지 않고, `@NotNull`이 없으면 묶음 전체가 빠져도 통과한다 |
| 환경 변수로 받는 주소 | `@Pattern`. 변수가 없으면 `${VAR}` 글자가 그대로 들어오고 `@NotBlank`는 이를 통과시킨다 |
| 값 사이의 관계 | 생성자 |

- 키가 없으면 숫자는 0, 객체와 목록은 null이다.
- 검사에 실패하면 거절된 값이 오류 로그에 그대로 나온다. 비밀값에는 `@NotBlank`만 쓴다. record의 `toString()`도 모든 값을 출력하므로 비밀값이 든 record는 로그에 남기지 않는다.

예시다. 지금 코드에 이 검사를 넣으라는 뜻은 아니다.

```java
@NotNull @Pattern(regexp = "https?://[^\\s${}]+", message = "http 주소여야 한다") String baseUrl
```

```java
@Validated
@ConfigurationProperties("easy-policy.indexing")
public record IndexingProperties(@NotNull Duration lease, @NotNull Duration heartbeat) {
    public IndexingProperties {
        // 생성자는 @NotNull 검사보다 먼저 실행된다. null은 @NotNull에 맡긴다
        if (lease != null && heartbeat != null && heartbeat.compareTo(lease) >= 0) {
            throw new IllegalArgumentException("easy-policy.indexing.heartbeat는 lease보다 짧아야 한다");
        }
    }
}
```

## 5. 추가하거나 바꿀 때

추가:
1. 2절의 표로 파일을 정해 yml에 쓰고, 그 접두사의 record에 필드, `@param` 설명, 검사를 더한다.
2. 프로파일 yml에만 있는 값이면 `src/test/resources/config/application.yml`에도 넣는다. 기본 테스트는 프로파일 없이 실행한다.
3. 새 환경 변수면 `docker-compose.yml`과 [Docker 배포](../../../../docs/project/infra/docker/01-deployment.md)를 고친다.

키 변경: 모든 `application*.yml`(테스트 포함), record의 필드나 접두사, `@ConditionalOnProperty`, 테스트의 `properties`·`withPropertyValues`, 오류 문구, 문서를 고친다. yml에 남은 옛 키는 오류 없이 무시되므로 저장소 전체에서 옛 키를 검색해 확인한다.

## 6. 프로파일 지정

환경 변수 `SPRING_PROFILES_ACTIVE`에 `local`이나 `prod`를 준다. 로컬 Compose는 `docker-compose.yml`에 들어 있고, PC에서 직접 실행할 때는 변수를 준 뒤 `./gradlew bootRun`을 실행한다. yml에 `spring.profiles.active`를 쓰지 않는다.

## 7. 테스트에서 값 주기

| 상황 | 방법 |
|---|---|
| 클래스 하나 | record를 직접 만든다: `new ContextBuilder(new ChatProperties(4000))`. `@Validated` 검사는 돌지 않는다 |
| 바인딩과 검사 | `ApplicationContextRunner` |
| 전체 컨텍스트 | `@SpringBootTest(properties = "easy-policy.parsing.max-pages=3")` |
| local·prod의 실제 값 | `ConfigDataApplicationContextInitializer`와 `spring.profiles.active`(`EmbeddingConfigTest`) |

```java
new ApplicationContextRunner()
        .withUserConfiguration(ChatConfig.class)
        .withPropertyValues("easy-policy.chat.context-tokens=0")
        .run(context -> assertThat(context).hasFailed());
```
