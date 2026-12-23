---
paths:
  - "src/main/java/**/{controller,service,dto,domain}/**/*.java"
---

# DTO record 규칙

## 핵심 규칙
1. DTO(요청, 응답, 검색 조건, projection)는 모두 `record`다.
2. 컬렉션은 compact constructor에서 `List.copyOf`로 복사한다. 요청 DTO는 `null`이면 그대로 두어 Bean Validation이 검사하게 한다. 배열 필드는 쓰지 않는다.
3. projection의 기본은 `Projections.constructor`다. 인자 순서 오류는 컴파일에서 잡히지 않으므로 실제 DB에서 값을 확인하는 테스트가 필수다.
4. `@QueryProjection`은 집계·서브쿼리·조인 2개 이상이거나 생성자 인자가 5개 이상일 때만 쓴다.
5. `Projections.bean`, `Projections.fields`는 쓰지 않는다.

## 예시

```java
public record ChunkTreeUpdateRequest(
        @NotNull(message = "청크 목록이 필요합니다.")
        List<@Valid @NotNull(message = "비어 있는 청크가 있습니다.") ChunkNodeRequest> chunks
) {
    public ChunkTreeUpdateRequest {
        chunks = chunks == null ? null : List.copyOf(chunks);
    }
}
```

`List.copyOf`는 `null` 원소를 허용하지 않아 `[null]` 요청은 객체 생성 단계에서 실패한다. 400으로 응답되는지 테스트로 확인한다.

예외: 임베딩 벡터는 DTO가 아니라 `ai`·`search` 내부 값이므로 `float[]`를 쓴다. API 응답에 넣지 않는다.
