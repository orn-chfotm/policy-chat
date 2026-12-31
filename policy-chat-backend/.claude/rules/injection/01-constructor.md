---
paths:
  - "src/main/java/**/*.java"
---

# 생성자 주입과 Lombok 사용 범위

1. Spring Bean의 의존성은 생성자로 받는다. 필드는 `private final`, 클래스에 `@RequiredArgsConstructor`를 붙인다.
2. `@Autowired` 필드 주입과 setter 주입은 쓰지 않는다. 테스트 클래스의 `@Autowired` 필드는 예외다.
3. 생성자에 검사·변환이 있거나 `@Qualifier` 파라미터가 필요하면 생성자를 직접 쓴다. Lombok은 이 어노테이션을 생성자로 옮기지 않는다. 설정값은 `@Value`가 아니라 Properties record로 받는다([설정값](../config/01-properties.md)).
4. Lombok은 `@RequiredArgsConstructor`(Bean)와 `@NoArgsConstructor(access = AccessLevel.PROTECTED)`(Entity)만 쓴다. `@Getter`·`@Setter`·`@Data`·`@Builder`·`@Slf4j` 등은 쓰지 않는다.
5. DTO record, 예외, 테스트 코드에는 Lombok을 쓰지 않는다. Logger는 직접 선언한다.

```java
@Service
@RequiredArgsConstructor
public class ChatService {
    private final BoardService boardService;
    private final EmbeddingPort embeddingPort;
    private final SearchPort searchPort;
    private final ChatPort chatPort;
}
```

`final`을 빠뜨린 필드는 생성자에 들어가지 않아 실행 중 `null`이 된다.
