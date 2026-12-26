---
paths:
  - "src/main/java/**/{repository,service,domain}/**/*.java"
  - "src/main/resources/db/migration/**"
---

# Repository 규칙 (JPA / QueryDSL)

> 근거: [결정 D-30](../../../../docs/project/overview/03-decisions.md) (2026-12-26). 예시에서 `import`와 무관한 코드는 생략했다.

## 핵심 규칙
1. 직접 작성하는 쿼리는 기본적으로 QueryDSL로 쓴다. 쿼리 종류에 따라 아래 표의 방식을 고른다(아래 1절).
2. 정적·단순 쿼리는 파생 메서드 쿼리 또는 `@Query`(JPQL)로 쓴다.
3. 동적 검색·복잡한 조인은 Custom Repository + `JPAQueryFactory`로 쓴다. 동적 조건은 `where` 다중 파라미터 조합을 기본으로 하고, 조건을 단계적으로 쌓아야 하면 `BooleanBuilder`를 쓴다.
4. native query는 5절의 경우만 허용한다. 쓰는 이유를 메서드 Javadoc에 적는다.
5. Spring Data interface와 Custom Repository interface는 파일을 나누고, 서로 상속하지 않고 Service에 각각 주입한다.
6. 하위 데이터는 소속 조건을 함께 건다.
7. 정렬 필드는 허용 목록으로 매핑한다. 사용자 입력으로 정렬 경로를 만들지 않는다.
8. 벌크 연산 전에 `flush`, 후에 `clear`한다. `updatedAt`은 직접 `set`한다.

## 1. 쿼리 방식 고르기

| 쿼리 | 방식 | 위치 |
|---|---|---|
| 고정 조건 2개 이하의 단순 조회 | 파생 메서드 쿼리 | `PostRepository` |
| 조건이 고정이지만 메서드 이름이 길어지는 조회 | `@Query`(JPQL) | `PostRepository` |
| 고정 조건의 벌크 update·delete | `@Query`(JPQL) 또는 QueryDSL. 아래 기준으로 고른다 | `@Query`는 `PostRepository`, QueryDSL은 `PostQueryRepository` / `Impl` |
| 값에 따라 조건이 달라지는 검색, 2개 이상 테이블 조인, 프로젝션·집계, 잠금 조회 | QueryDSL (`JPAQueryFactory`) | `PostQueryRepository` / `Impl` |
| DB 전용 문법이 필요한 경우(아래 5절) | native query | `PostQueryRepository` / `Impl` |

- 판단이 애매하면 QueryDSL로 쓴다.
- 벌크 update·delete는 메서드 하나에서만 쓰는 단순 조건이면 `@Query`로 쓴다. 여러 메서드가 같은 조건 식을 함께 쓰거나(예: 색인 Job의 owner·fence·state 조건), 같은 저장소에 QueryDSL 쿼리가 이미 있으면 QueryDSL로 쓴다. 조건 식을 `BooleanExpression` 메서드 하나로 모아 메서드마다 조건이 달라지는 것을 막는다.
- `@Query`에는 문자열 결합을 쓰지 않는다. 값은 항상 `:name` 파라미터로 넘긴다.
- `@Query`가 동적 조건(`:x is null or ...`)을 흉내 내기 시작하면 QueryDSL로 옮긴다.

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

    // @Query: 고정 조건의 벌크 update. 영속성 컨텍스트를 비운다(핵심 규칙 8)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Post p set p.status = :to, p.updatedAt = :now where p.boardId = :boardId and p.status = :from")
    int changeStatus(@Param("boardId") Long boardId, @Param("from") PostStatus from,
            @Param("to") PostStatus to, @Param("now") Instant now);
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

- 행 잠금 조회는 QueryDSL의 `setLockMode(LockModeType.PESSIMISTIC_WRITE)`를 쓴다. 발행 전환의 board row 잠금, 소유권을 확인하는 Job 잠금이 여기에 해당한다.

```java
public Optional<Board> findWithLock(Long boardId) {
    return Optional.ofNullable(queryFactory.selectFrom(board)
            .where(board.id.eq(boardId))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne());
}
```

- native query는 JPQL·QueryDSL로 표현할 수 없는 아래 경우만 허용한다. 해당 쿼리는 실제 PostgreSQL에서 테스트한다.

| 경우 | 예 | 이유 |
|---|---|---|
| `FOR UPDATE SKIP LOCKED` | Job claim | JPQL에 `SKIP LOCKED`가 없다. 동시 실행 테스트를 함께 둔다 |
| DB 시계 기준 계산 | lease 시작·갱신(`now() + interval`), 만료 비교(`lease_until < now()`), 처리 시각이 지난 정리 대상 조회 | claim과 같은 DB 시계를 써야 서버마다 시계가 달라도 판정이 일치한다 |
| `INSERT ... ON CONFLICT` | 정리 기록 등록(upsert) | JPQL로 쓸 수 없다 |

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
