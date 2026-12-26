---
paths:
  - "src/main/java/**/{repository,service,domain}/**/*.java"
  - "src/main/resources/db/migration/**"
---

# Repository 규칙 (JPA / QueryDSL)

> 근거: [결정 D-30](../../../../docs/project/overview/03-decisions.md) (2026-12-26 개정). 예시에서 `import`와 무관한 코드는 생략했다.

## 핵심 규칙
1. **기본값**: 단순 정적 조회·파생 쿼리는 Spring Data 메서드 쿼리 또는 `@Query`(JPQL)를 쓴다.
2. **QueryDSL 필수**: 아래 중 하나라도 해당하면 QueryDSL(Custom Repository + `JPAQueryFactory`)을 쓴다. 3보다 우선한다.
   - 검색 조건이 2개 이상 조합된다(동적 `where`).
   - 2개 이상의 쿼리가 같은 조건 식(`BooleanExpression` 등)을 재사용한다.
   - 타입 안전한 다중 조인이나 DTO 프로젝션이 필요하다.
3. **예외 허용**: 벌크 수정(`@Modifying`), DB 고유 힌트·native 쿼리는 `@Query`를 허용한다. 같은 저장소나 QueryDSL 옆에 둘 때는 사유를 주석으로 남긴다.
4. 동적 조건은 `where` 다중 파라미터 조합을 기본으로 하고, 조건을 `or`로 묶거나 단계적으로 쌓아야 하면 `BooleanBuilder`를 쓴다.
5. 두 방식은 파일로 나눈다. `PostRepository`는 메서드 쿼리·`@Query`, `PostQueryRepository`/`Impl`은 QueryDSL이다. 두 interface는 서로 상속하지 않고 Service에 각각 주입한다(아래 2절).
6. 하위 데이터는 소속 조건을 함께 건다.
7. 정렬 필드는 허용 목록으로 매핑한다. 사용자 입력으로 정렬 경로를 만들지 않는다.
8. 벌크 연산 전에 `flush`, 후에 `clear`한다. `updatedAt`은 직접 `set`한다.

> 조회는 동적 조건이나 조건 식 재사용이 있으면 QueryDSL을 사용한다. 단순 정적 조회와 `@Modifying` 벌크 쿼리(`changeStatus` 등)는 `@Query`를 허용하며, 기존 QueryDSL 저장소 옆에 둘 때는 사유를 주석으로 남긴다.

### 한눈에 보는 예시

```java
public interface PostRepository extends JpaRepository<Post, Long> {

    // 예외(@Query): PK·상태 기반 벌크 수정이라 검색 조건(BooleanExpression)과 무관하다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Post p set p.status = :status, p.updatedAt = :now where p.id in :ids")
    int changeStatus(@Param("ids") List<Long> ids, @Param("status") PostStatus status, @Param("now") Instant now);
}

@Repository
public class PostQueryRepositoryImpl implements PostQueryRepository {

    private final JPAQueryFactory queryFactory;

    public PostQueryRepositoryImpl(EntityManager entityManager) {
        this.queryFactory = new JPAQueryFactory(entityManager);
    }

    // QueryDSL: 동적 검색 + 조건 식 재사용 대상
    @Override
    public List<Post> findByCondition(Long boardId, PostSearchCondition cond) {
        return queryFactory
                .selectFrom(post)
                .where(post.boardId.eq(boardId), statusEq(cond.status()), titleContains(cond.keyword()))
                .fetch();
    }

    // QueryDSL: findByCondition과 같은 조건 식을 재사용한다
    @Override
    public long countPublished(Long boardId, PostSearchCondition cond) {
        Long count = queryFactory
                .select(post.count())
                .from(post)
                .where(post.boardId.eq(boardId), statusEq(PostStatus.PUBLISHED), titleContains(cond.keyword()))
                .fetchOne();
        return count == null ? 0 : count;
    }

    private BooleanExpression statusEq(PostStatus status) {
        return status != null ? post.status.eq(status) : null;
    }

    private BooleanExpression titleContains(String keyword) {
        return keyword != null && !keyword.isBlank() ? post.title.containsIgnoreCase(keyword) : null;
    }
}
```

## 1. 한눈에 보는 선택표

| 쿼리 유형 | 선택 | 이유 |
|---|---|---|
| PK·상태 기반 벌크 수정 (`changeStatus`) | `@Query` + `@Modifying` | QueryDSL 벌크는 영속성 컨텍스트 동기화·가독성 이점이 적다 |
| 파라미터 조합 검색 (`findByCondition`, 3절의 `search`) | QueryDSL | `null` 조건을 무시하고 `BooleanExpression`을 재사용할 수 있다 |
| 같은 조건을 공유하는 파생 조회 (`countPublished`) | QueryDSL | 조건 중복을 막는다 |
| 고정 조건 + 단순 집계·존재 여부 | `@Query` (또는 파생 쿼리) | Custom·Q-타입 조합의 보일러플레이트를 줄인다 |
| DB 고유 힌트·CTE·윈도우 함수, `SKIP LOCKED`, `ON CONFLICT`, DB 시계 계산 | `@Query(nativeQuery = true)` 또는 별도 조회 계층(`*QueryRepositoryImpl`의 native) | JPQL·QueryDSL의 한계를 피한다(아래 5절) |

- 벌크 수정이라도 여러 쿼리가 같은 조건 식을 쓰면 핵심 규칙 2가 3보다 우선한다. 예: 색인 Job의 상태 변경 4개는 owner·fence·state 조건을 함께 쓰므로 QueryDSL이다(아래 5절 예시).
- 메서드 쿼리는 고정 조건 2개 이하에 쓴다. 그보다 길어지면 `@Query`로 쓴다.
- `@Query`에는 문자열 결합을 쓰지 않는다. 값은 항상 `:name` 파라미터로 넘긴다.
- `@Query`가 동적 조건(`:x is null or ...`)을 흉내 내기 시작하면 QueryDSL로 옮긴다.
- 이미 QueryDSL로 쓴 단순 쿼리(예: board 잠금 조회)를 이 규칙 때문에 옮기지는 않는다. 새로 쓰거나 고칠 때 적용한다.

### 리뷰 체크리스트

- [ ] 동적 조건 또는 조건 식(`BooleanExpression` 등) 재사용이 있는가? → 예면 QueryDSL
- [ ] `@Modifying` 벌크 수정 또는 native 전용 문법인가? → 예면 `@Query` (주석 필수)
- [ ] 기존 QueryDSL 저장소와 같은 파일·interface에 `@Query`나 native를 뒀다면 이유 주석이 있는가?
- [ ] 문서 규칙 문장과 아래 예시 코드의 선택이 일치하는가?

## 2. 파일 3개로 나눈다

| 파일 | 역할 |
|---|---|
| `PostRepository` | `extends JpaRepository`. 제공 함수, 파생 쿼리, `@Query` |
| `PostQueryRepository` | Custom Repository interface. 아무것도 상속하지 않는다 |
| `PostQueryRepositoryImpl` | `@Repository`. `JPAQueryFactory`로 구현 |

```java
public interface PostRepository extends JpaRepository<Post, Long> {

    // 파생 메서드 쿼리: 고정 조건 2개 이하
    Optional<Post> findByIdAndBoardId(Long id, Long boardId);

    // @Query: 고정 조건이지만 메서드 이름이 길어지는 조회
    @Query("""
            select p from Post p
            where p.boardId = :boardId and p.status = :status and p.sourcePostId is null
            order by p.id desc""")
    List<Post> findOriginals(@Param("boardId") Long boardId, @Param("status") PostStatus status);

    // 예외(@Query): PK·상태 기반 벌크 수정이라 검색 조건(BooleanExpression)과 무관하다. 영속성 컨텍스트를 비운다(핵심 규칙 8)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Post p set p.status = :status, p.updatedAt = :now where p.id in :ids")
    int changeStatus(@Param("ids") List<Long> ids, @Param("status") PostStatus status, @Param("now") Instant now);
}

public interface PostQueryRepository {
    Page<PostSummaryResponse> search(Long boardId, PostSearchCondition condition, Pageable pageable);
}
```

Service는 두 interface를 각각 주입한다.

```java
@Service
@RequiredArgsConstructor
public class PostService {
    private final PostRepository postRepository;
    private final PostQueryRepository postQueryRepository;
}
```

❌ `PostRepository extends JpaRepository<...>, PostQueryRepository`: 호출부에서 둘이 구별되지 않는다.

## 3. 동적 검색과 조인 (QueryDSL)

검색 조건은 record로 받는다.

```java
public record PostSearchCondition(PostStatus status, String keyword, Instant publishedFrom) {
}
```

### where 다중 파라미터 (기본)

조건마다 `BooleanExpression`을 돌려주는 메서드를 만들고, 값이 없으면 `null`을 돌려준다. `where`는 `null` 인자를 무시한다.

```java
@Repository
public class PostQueryRepositoryImpl implements PostQueryRepository {

    private static final Map<String, ComparableExpressionBase<?>> SORTS = Map.of(
            "publishedAt", post.publishedAt,
            "title", post.title);

    private final JPAQueryFactory queryFactory;

    public PostQueryRepositoryImpl(EntityManager entityManager) {
        this.queryFactory = new JPAQueryFactory(entityManager);
    }

    @Override
    public Page<PostSummaryResponse> search(Long boardId, PostSearchCondition condition, Pageable pageable) {
        List<PostSummaryResponse> content = queryFactory
                .select(Projections.constructor(PostSummaryResponse.class,
                        post.id, post.title, post.status, board.name, post.publishedAt))
                .from(post)
                // 연관관계 없이 id 컬럼으로 조인한다
                .join(board).on(board.id.eq(post.boardId))
                .where(
                        post.boardId.eq(boardId),          // 소속 조건(핵심 규칙 6)
                        statusEq(condition.status()),
                        titleContains(condition.keyword()),
                        publishedFrom(condition.publishedFrom()))
                .orderBy(orders(pageable.getSort()))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        JPAQuery<Long> count = queryFactory
                .select(post.count())
                .from(post)
                .where(post.boardId.eq(boardId), statusEq(condition.status()),
                        titleContains(condition.keyword()), publishedFrom(condition.publishedFrom()));
        return PageableExecutionUtils.getPage(content, pageable, count::fetchOne);
    }

    private BooleanExpression statusEq(PostStatus status) {
        return status == null ? null : post.status.eq(status);
    }

    private BooleanExpression titleContains(String keyword) {
        return keyword == null || keyword.isBlank() ? null : post.title.containsIgnoreCase(keyword);
    }

    private BooleanExpression publishedFrom(Instant from) {
        return from == null ? null : post.publishedAt.goe(from);
    }

    // 정렬은 허용 목록으로만 매핑한다(핵심 규칙 7)
    private OrderSpecifier<?>[] orders(Sort sort) {
        List<OrderSpecifier<?>> orders = sort.stream()
                .filter(order -> SORTS.containsKey(order.getProperty()))
                .map(order -> new OrderSpecifier<>(order.isAscending() ? Order.ASC : Order.DESC,
                        SORTS.get(order.getProperty())))
                .collect(Collectors.toCollection(ArrayList::new));
        if (orders.isEmpty()) {
            orders.add(post.id.desc());
        }
        return orders.toArray(OrderSpecifier[]::new);
    }
}
```

### BooleanBuilder

조건끼리 `or`로 묶거나, 앞 조건에 따라 다음 조건이 달라지는 경우에 쓴다.

```java
private BooleanBuilder keywordCondition(String keyword, boolean includeContent) {
    BooleanBuilder builder = new BooleanBuilder();
    if (keyword == null || keyword.isBlank()) {
        return builder;   // 빈 builder는 조건이 없는 것으로 처리된다
    }
    builder.or(post.title.containsIgnoreCase(keyword));
    if (includeContent) {
        builder.or(postChunk.content.containsIgnoreCase(keyword));
    }
    return builder;
}
```

❌ 조건을 문자열로 이어 붙여 JPQL을 만든다: 입력 값이 쿼리에 섞이고 컴파일 시점에 검사되지 않는다.

## 4. 소속 조건

청크·파일·관계는 id만으로 조회하지 않고 `postId`를 함께 건다. 다른 글의 데이터가 섞이는 것을 막는다.

```java
// ✅
postChunkRepository.findByIdAndPostId(chunkId, postId);
// ❌ 다른 글의 청크를 수정할 수 있다
postChunkRepository.findById(chunkId);
```

## 5. 잠금과 native query

- 단순 행 잠금 조회는 `@Lock(LockModeType.PESSIMISTIC_WRITE)` + `@Query`를 기본으로 한다.
- 잠금 조건을 다른 쿼리와 함께 쓰면 QueryDSL의 `setLockMode`를 쓴다(핵심 규칙 2). 소유권을 확인하는 색인 Job 잠금(`lockOwned`)은 상태 변경과 같은 `owned()` 조건을 쓰므로 QueryDSL이다. 기존 board 잠금(`BoardQueryRepositoryImpl.findWithLock`)은 QueryDSL로 이미 쓰여 있어 그대로 둔다.

```java
// ✅ 기본: 단순 행 잠금
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select b from Board b where b.id = :boardId")
Optional<Board> findWithLock(@Param("boardId") Long boardId);

// ✅ 잠금 조건을 다른 쿼리와 함께 쓸 때: QueryDSL
public Optional<Board> findWithLock(Long boardId) {
    return Optional.ofNullable(queryFactory.selectFrom(board)
            .where(board.id.eq(boardId))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne());
}
```

- native query는 JPQL·QueryDSL로 표현할 수 없는 DB 전용 문법이 필요할 때만 쓴다. `@Query(nativeQuery = true)` 또는 별도 조회 계층(`*QueryRepositoryImpl`에서 `EntityManager`로 실행)에 두고, 메서드 Javadoc에 사유를 적는다. 해당 쿼리는 실제 PostgreSQL에서 테스트한다. 이 프로젝트의 경우는 아래와 같다.

| 경우 | 예 | 이유 |
|---|---|---|
| `FOR UPDATE SKIP LOCKED` | Job claim | JPQL에 `SKIP LOCKED`가 없다. 동시 실행 테스트를 함께 둔다 |
| DB 시계 기준 계산 | lease 시작·갱신(`now() + interval`), 만료 비교(`lease_until < now()`), 처리 시각이 지난 정리 대상 조회 | claim과 같은 DB 시계를 써야 서버마다 시계가 달라도 판정이 일치한다 |
| `INSERT ... ON CONFLICT` | 정리 기록 등록(upsert) | JPQL로 쓸 수 없다 |
| DB 고유 힌트·CTE·윈도우 함수 | (아직 없음) | JPQL·QueryDSL로 표현할 수 없다 |

```java
/** claim과 같은 DB 시계로 lease를 늘린다. JPQL에 interval 계산이 없어 native를 쓴다. */
@Override
public boolean extendLease(ClaimedJob job, Duration lease) {
    return entityManager.createNativeQuery("""
                    update indexing_jobs set lease_until = now() + :millis * interval '1 millisecond',
                        updated_at = now()
                    where job_id = :jobId and owner = :owner and fence = :fence
                        and state in ('RUNNING', 'VERIFYING')""")
            .setParameter("millis", lease.toMillis())
            .setParameter("jobId", job.jobId())
            .setParameter("owner", job.owner())
            .setParameter("fence", job.fence())
            .executeUpdate() == 1;
}
```

❌ 위 경우가 아닌 단순 update·delete·잠금 조회를 native로 쓴다: `@Query` 또는 QueryDSL로 쓴다.

```java
// ✅ 여러 update가 같은 소유권 조건을 쓰므로 QueryDSL update로 쓰고 조건 식을 한 곳에 둔다
@Override
public boolean changeState(ClaimedJob job, IndexingJobState state) {
    entityManager.flush();   // 핵심 규칙 8: 쌓인 Entity 변경을 먼저 반영한다
    long changed = queryFactory.update(indexingJob)
            .set(indexingJob.state, state)
            .set(indexingJob.updatedAt, now())
            .where(owned(job))
            .execute();
    entityManager.clear();   // 벌크 update는 영속성 컨텍스트를 거치지 않는다
    return changed == 1;
}

/** 진행 중이고 owner·fence가 같은 작업 */
private BooleanExpression owned(ClaimedJob job) {
    return indexingJob.id.eq(job.jobId())
            .and(indexingJob.owner.eq(job.owner()))
            .and(indexingJob.fence.eq(job.fence()))
            .and(indexingJob.state.in(IndexingJobState.RUNNING, IndexingJobState.VERIFYING));
}

/** 수정 시각. PostgreSQL 정밀도(마이크로초)로 자른다. */
private Instant now() {
    return Instant.now().truncatedTo(ChronoUnit.MICROS);
}
```
