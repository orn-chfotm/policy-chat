---
paths:
  - "src/main/java/**/{controller,service,dto,domain}/**/*.java"
---

# 객체 변환 규칙 (DTO ↔ Entity)

## 핵심 규칙
1. 객체를 받아 완성된 객체를 반환한다. `new` 후 `setX()`를 나열하지 않는다.
2. 요청 → Entity는 요청 record의 `toEntity(...)`, 수정은 `toUpdate(...)`가 맡는다. 수정 값은 `domain/`의 record에 담는다.
3. Entity → 응답은 응답 record의 `static from(entity)`가 맡는다.
4. 변환은 Service의 트랜잭션 안에서 한다. Controller는 Entity를 받거나 반환하지 않는다.
5. 별도 Mapper 클래스를 두지 않는다. DTO는 repository를 호출하지 않는다.

## 예시

```java
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PostService {

    private final PostRepository postRepository;

    public PostResponse get(Long postId) {
        return postRepository.findById(postId)
                .map(PostResponse::from)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND));
    }

    @Transactional
    public PostResponse create(Long boardId, PostCreateRequest request) {
        return PostResponse.from(postRepository.save(request.toEntity(boardId)));
    }
}
```

`open-in-view`가 `false`이므로 트랜잭션 밖에서 LAZY 연관관계를 읽으면 `LazyInitializationException`이 난다.
