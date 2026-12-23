---
paths:
  - "src/main/java/**/{repository,service,domain}/**/*.java"
  - "src/main/resources/db/migration/**"
---

# Repository 규칙 (JPA / QueryDSL)

> 예시에서 `import`와 무관한 코드는 생략했다.

## 핵심 규칙
1. Spring Data 함수와 QueryDSL 쿼리는 interface를 나눠 각각의 파일에 둔다.
2. 두 interface는 서로 상속하지 않고 Service에 각각 주입한다.
3. 직접 작성하는 쿼리는 QueryDSL로 쓴다. `@Query`, 문자열 JPQL은 쓰지 않는다. native query는 4절의 경우만 허용한다.
4. 파생 쿼리 메서드는 고정 조건 2개 이하의 단순 조회에만 쓴다.
5. 검색 조건은 record로 전달하고 동적 조건은 `BooleanExpression`(값이 없으면 `null`)으로 조합한다.
6. 하위 데이터는 소속 조건을 함께 건다.
7. 정렬 필드는 허용 목록으로 매핑한다. 사용자 입력으로 정렬 경로를 만들지 않는다.
8. 벌크 연산 전에 `flush`, 후에 `clear`한다. `updatedAt`은 직접 `set`한다.

## 1. 파일 3개로 나눈다

| 파일 | 역할 |
|---|---|
| `PostRepository` | `extends JpaRepository`. 제공 함수와 파생 쿼리 |
| `PostQueryRepository` | QueryDSL 쿼리 interface. 아무것도 상속하지 않는다 |
| `PostQueryRepositoryImpl` | `@Repository`. `JPAQueryFactory`로 구현 |

```java
public interface PostRepository extends JpaRepository<Post, Long> {
    Optional<Post> findByIdAndBoardId(Long id, Long boardId);
}

public interface PostQueryRepository {
    List<PostSummaryResponse> findSummaries(Long boardId);
}
```

❌ `PostRepository extends JpaRepository<...>, PostQueryRepository`: 호출부에서 둘이 구별되지 않는다.

## 2. 소속 조건

청크·파일·관계는 id만으로 조회하지 않고 `postId`를 함께 건다. 다른 글의 데이터가 섞이는 것을 막는다.

```java
// ✅
postChunkRepository.findByIdAndPostId(chunkId, postId);
// ❌ 다른 글의 청크를 수정할 수 있다
postChunkRepository.findById(chunkId);
```

## 3. 동적 조건

```java
private BooleanExpression statusEq(PostStatus status) {
    return status == null ? null : post.status.eq(status);
}
```

## 4. 잠금과 Job claim

- 발행 전환은 board row를 잠근다. QueryDSL의 `setLockMode(LockModeType.PESSIMISTIC_WRITE)`를 쓴다.
- Job claim의 `FOR UPDATE SKIP LOCKED`는 표현할 수 없으면 native query를 허용한다. 이 쿼리는 실제 PostgreSQL에서 동시 실행 테스트를 한다.
