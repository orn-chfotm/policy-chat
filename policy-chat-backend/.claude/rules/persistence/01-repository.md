---
paths:
  - "src/main/java/**/{repository,service,domain}/**/*.java"
  - "src/main/resources/db/migration/**"
---

# Repository 규칙 (JPA / @Query / QueryDSL)

> 근거: [결정 D-30](../../../../docs/project/overview/03-decisions.md) (2026-12-26 개정). 예시에서 `import`와 무관한 코드는 생략했다.

## 핵심 규칙
1. **1순위는 JPA 기본 기능이다.** `findById`, `save`, `deleteById`, 파생 메서드 쿼리, 엔티티 메서드로 값을 바꾸고 dirty checking으로 저장하는 방식을 먼저 쓴다. PK 하나로 읽고·바꾸고·지우는 일에 직접 쿼리를 쓰지 않는다.
2. **직접 쿼리(`@Query` 또는 QueryDSL)는 아래 경우에만 쓴다.**
   - 복잡한 조회 조건(값에 따라 켜고 끄는 조건, 파생 메서드 이름으로 읽기 어려운 조건)
   - 1:N 조회의 N+1 개선(fetch join 등)
   - JOIN이나 SELECT를 직접 명시해야 할 때(조인, DTO 프로젝션, 집계)
   - 여러 행을 한 번에 바꾸는 벌크 수정·삭제
   - 동시성 제어를 위해 조건을 원자적으로 걸어야 하는 조건부 update·잠금 조회, 동시에 지워질 수 있는 행의 멱등 삭제
   - DB 전용 문법이 필요할 때(native, 아래 5절)
3. **`@Query`와 QueryDSL 사이**: 조건이 고정이면 `@Query`, 조건이 값에 따라 달라지거나(동적 `where`) 2개 이상의 쿼리가 같은 조건 식을 재사용하면 QueryDSL을 쓴다.
4. 동적 조건은 `where` 다중 파라미터 조합을 기본으로 하고, 조건을 `or`로 묶거나 단계적으로 쌓아야 하면 `BooleanBuilder`를 쓴다.
5. 파일을 나눈다. `PostRepository`는 JPA 기본 기능·파생 쿼리·`@Query`, `PostQueryRepository`/`Impl`은 QueryDSL과 `EntityManager` native다. 두 interface는 서로 상속하지 않고 Service에 각각 주입한다(아래 2절).
6. 직접 쿼리에는 2의 어느 경우인지 주석이나 Javadoc으로 사유를 남긴다.
7. 하위 데이터는 소속 조건을 함께 건다.
8. 정렬 필드는 허용 목록으로 매핑한다. 사용자 입력으로 정렬 경로를 만들지 않는다.
9. 벌크 연산 전에 `flush`, 후에 `clear`한다. `updatedAt`은 직접 `set`한다.
10. 사용자 API의 수정·삭제 대상이 없으면(조회 결과 없음, 영향 행 0건) 0건으로 넘기지 않고 `ApplicationException`을 던져 `FailResponse`로 수정 실패·삭제 실패를 알린다. Worker 내부의 0건은 정상 신호라 예외로 바꾸지 않는다(아래 6절).

## 1. 선택 순서

```text
1) JPA 기본 기능으로 되는가?            → findById / save / deleteById / 파생 쿼리 / 엔티티 메서드 + dirty checking
2) 아니면, 핵심 규칙 2의 경우인가?       → 직접 쿼리. 아니면 1)로 다시 설계한다
3) 직접 쿼리라면 조건이 고정인가?        → @Query
   조건이 동적이거나 조건 식을 재사용하는가? → QueryDSL
   DB 전용 문법인가?                     → native(@Query(nativeQuery = true) 또는 *QueryRepositoryImpl)
```

| 쿼리 유형 | 선택 | 이유 |
|---|---|---|
| PK 단건 조회·상태 변경·삭제 | `findById` + 엔티티 메서드, `deleteById` | 변경 규칙을 엔티티 메서드에 모으고 dirty checking에 맡긴다([Entity 규칙](02-entity.md)). 동시에 지워질 수 있는 행은 아래 2절의 예외 |
| 고정 조건 2개 이하의 조회 | 파생 메서드 쿼리 | 메서드 이름으로 조건이 드러난다 |
| 고정 조건이 많거나 파생 이름으로 읽기 어려운 조회, 고정 조건의 집계·존재 여부 | `@Query` | 파생 이름이 길어지는 것을 막는다 |
| 여러 행을 한 번에 바꾸는 벌크 수정 (`changeStatus`) | `@Query` + `@Modifying` | 엔티티를 하나씩 읽어 바꾸면 행 수만큼 update가 나간다 |
| 파라미터 조합 검색 (`search`) | QueryDSL | `null` 조건을 무시하고 `BooleanExpression`을 재사용한다 |
| 같은 조건을 공유하는 여러 쿼리 (`countPublished`) | QueryDSL | 조건 식을 한 곳에 둔다 |
| 조인·DTO 프로젝션 | `@Query`(고정) 또는 QueryDSL(동적) | SELECT·JOIN을 직접 명시한다 |
| 소유권(owner·fence)을 확인하는 조건부 update·잠금 | QueryDSL | 확인과 수정을 한 문장에서 원자적으로 하고, 여러 쿼리가 같은 소유권 조건을 쓴다(아래 5절) |
| `SKIP LOCKED`, DB 시계 계산, `ON CONFLICT`, DB 고유 힌트 | native | JPA 표준 JPQL·QueryDSL로 표현할 수 없다(아래 5절) |

- 파생 메서드 쿼리의 record 프로젝션(`Optional<PostBoardId> findBoardIdById(Long id)`)은 1순위 기능으로 본다.
- `@Query`에는 문자열 결합을 쓰지 않는다. 값은 항상 `:name` 파라미터로 넘긴다.
- `@Query`가 동적 조건(`:x is null or ...`)을 흉내 내기 시작하면 QueryDSL로 옮긴다.
- 이미 직접 쿼리로 쓴 단순 쿼리(예: board 잠금 조회)를 이 규칙 때문에 옮기지는 않는다. 새로 쓰거나 고칠 때 적용한다.

### 리뷰 체크리스트

- [ ] `findById`·`save`·`deleteById`·파생 쿼리·dirty checking으로 되는 일을 직접 쿼리로 쓰지 않았는가?
- [ ] 직접 쿼리라면 핵심 규칙 2의 어느 경우인지 사유 주석이 있는가?
- [ ] 동적 조건이나 조건 식 재사용이 있으면 QueryDSL, 고정 조건이면 `@Query`인가?
- [ ] native는 5절의 경우이고 실제 PostgreSQL 테스트가 있는가?
- [ ] 문서 규칙 문장과 예시 코드의 선택이 일치하는가?

## 2. 파일 3개로 나눈다

| 파일 | 역할 |
|---|---|
| `PostRepository` | `extends JpaRepository`. 제공 함수, 파생 쿼리, `@Query` |
| `PostQueryRepository` | Custom Repository interface. 아무것도 상속하지 않는다 |
| `PostQueryRepositoryImpl` | `@Repository`. `JPAQueryFactory`로 구현하고, 5절의 native도 여기에 둔다 |

```java
public interface PostRepository extends JpaRepository<Post, Long> {

    // 1순위: 파생 메서드 쿼리(고정 조건 2개 이하)
    Optional<Post> findByIdAndBoardId(Long id, Long boardId);

    // 1순위: 파생 쿼리의 record 프로젝션
    Optional<PostBoardId> findBoardIdById(Long id);

    // @Query: 고정 조건이 많아 파생 이름으로 읽기 어려운 조회
    @Query("""
            select p from Post p
            where p.boardId = :boardId and p.status = :status and p.sourcePostId is null
            order by p.id desc""")
    List<Post> findOriginals(@Param("boardId") Long boardId, @Param("status") PostStatus status);

    // @Query: 여러 행을 한 번에 바꾸는 벌크 수정. 영속성 컨텍스트를 비운다(핵심 규칙 9)
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Post p set p.status = :status, p.updatedAt = :now where p.id in :ids")
    int changeStatus(@Param("ids") List<Long> ids, @Param("status") PostStatus status, @Param("now") Instant now);
}

public interface PostQueryRepository {

    /** 게시판의 글을 조건으로 검색한다. 조건 값이 {@code null}이면 그 조건을 걸지 않는다. */
    Page<PostSummaryResponse> search(Long boardId, PostSearchCondition condition, Pageable pageable);

    /** {@link #search}와 같은 제목 조건으로 게시판의 발행 글 수를 센다. */
    long countPublished(Long boardId, String keyword);
}
```

PK 하나로 처리하는 일은 직접 쿼리 없이 쓴다.

```java
@Service
@RequiredArgsConstructor
public class PostService {
    private final PostRepository postRepository;
    private final PostQueryRepository postQueryRepository;

    /** 글을 승인한다. 상태 검사는 엔티티 메서드가 하고 저장은 dirty checking에 맡긴다. */
    @Transactional
    public void approve(Long postId, Instant now) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND));
        post.approve(now);
    }
}

// ✅ 1순위: PK로 지운다(동시에 지워질 일이 없는 행)
postFileRepository.deleteById(fileId);

// ❌ PK 하나를 지우려고 직접 쿼리를 쓴다
queryFactory.delete(postFile).where(postFile.id.eq(fileId)).execute();
```

예외: 여러 트랜잭션이 같은 행을 동시에 지울 수 있으면 `deleteById`를 쓰지 않는다. `deleteById`는 select한 뒤 flush 때 delete를 보내므로, 그 사이 다른 트랜잭션이 먼저 지우면 0행 삭제 예외가 나고 호출한 트랜잭션이 롤백된다. 이때는 멱등 삭제를 `@Query`로 쓰고 사유를 남긴다(핵심 규칙 2의 동시성 제어).

```java
// @Query: 발행 전환과 정리 Worker가 같은 정리 기록을 동시에 지울 수 있어 멱등 삭제로 쓴다. 없으면 0건
@Modifying(flushAutomatically = true, clearAutomatically = true)
@Query("delete from IndexCleanup c where c.postId = :postId")
int deleteByPostId(@Param("postId") Long postId);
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

    // QueryDSL: 동적 검색 + 조인 + DTO 프로젝션
    @Override
    public Page<PostSummaryResponse> search(Long boardId, PostSearchCondition condition, Pageable pageable) {
        List<PostSummaryResponse> content = queryFactory
                .select(Projections.constructor(PostSummaryResponse.class,
                        post.id, post.title, post.status, board.name, post.publishedAt))
                .from(post)
                // 연관관계 없이 id 컬럼으로 조인한다
                .join(board).on(board.id.eq(post.boardId))
                .where(
                        post.boardId.eq(boardId),          // 소속 조건(핵심 규칙 7)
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

    // QueryDSL: search와 같은 조건 식(statusEq, titleContains)을 재사용한다
    @Override
    public long countPublished(Long boardId, String keyword) {
        Long count = queryFactory
                .select(post.count())
                .from(post)
                .where(post.boardId.eq(boardId), statusEq(PostStatus.PUBLISHED), titleContains(keyword))
                .fetchOne();
        return count == null ? 0 : count;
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

    // 정렬은 허용 목록으로만 매핑한다(핵심 규칙 8)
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

## 5. 잠금, 조건부 update, native

### 잠금 조회

단순 행 잠금은 `@Lock`과 파생 쿼리 또는 `@Query`를 쓴다.

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
Optional<Post> findWithLockById(Long id);
```

### 소유권을 확인하는 조건부 update (QueryDSL)

색인 Job은 서버 여러 대가 lease로 나눠 가진다. lease가 끝나면 다른 Worker가 Job을 가져가고 fence가 올라간다. `findById`로 읽고 Java에서 owner·fence를 확인한 뒤 dirty checking으로 저장하면, 읽은 뒤 저장하기 전에 다른 Worker가 가져간 경우를 막지 못한다. 그래서 확인과 수정을 `UPDATE ... WHERE owner AND fence` 한 문장으로 하고, 바뀐 행 수로 아직 주인인지 판단한다. 같은 소유권 조건을 여러 쿼리가 쓰므로 QueryDSL로 조건 식을 한 곳에 둔다.

```java
/** 진행 중이고 owner·fence가 같을 때만 상태를 바꾼다. 다른 Worker가 가져갔으면 {@code false}. */
@Override
public boolean changeState(ClaimedJob job, IndexingJobState state) {
    entityManager.flush();   // 핵심 규칙 9: 쌓인 Entity 변경을 먼저 반영한다
    long changed = queryFactory.update(indexingJob)
            .set(indexingJob.state, state)
            .set(indexingJob.updatedAt, now())
            .where(owned(job))
            .execute();
    entityManager.clear();   // 벌크 update는 영속성 컨텍스트를 거치지 않는다
    return changed == 1;
}

/** 소유권 조건을 함께 걸고 행을 잠근다. 없으면 다른 Worker가 가져간 것이다. */
@Override
public boolean lockOwned(ClaimedJob job) {
    // Entity를 올리지 않도록 id만 조회한다. 이후 벌크 update와 1차 캐시가 어긋나지 않는다
    Long lockedId = queryFactory.select(indexingJob.id)
            .from(indexingJob)
            .where(owned(job))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
    return lockedId != null;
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

❌ 이미 잠근 행이거나 소유권 경쟁이 없는 PK 단건 변경을 조건부 update로 쓴다: `findById` + 엔티티 메서드로 쓴다.

### native query

JPA 표준 JPQL·QueryDSL로 표현할 수 없는 DB 전용 문법이 필요할 때만 쓴다. `@Query(nativeQuery = true)` 또는 `*QueryRepositoryImpl`에서 `EntityManager`로 실행하고, 메서드 Javadoc에 사유를 적는다. 해당 쿼리는 실제 PostgreSQL에서 테스트한다.

| 경우 | 예 | 이유 |
|---|---|---|
| `FOR UPDATE SKIP LOCKED` | Job claim | JPQL에 `SKIP LOCKED`가 없다. 동시 실행 테스트를 함께 둔다 |
| DB 시계 기준 계산 | lease 시작·갱신(`now() + interval`), 만료 비교(`lease_until < now()`), 처리 시각이 지난 정리 대상 조회 | claim과 같은 DB 시계를 써야 서버마다 시계가 달라도 판정이 일치한다 |
| `INSERT ... ON CONFLICT` | 정리 기록 등록(upsert) | JPQL로 쓸 수 없다 |
| DB 고유 힌트 | (아직 없음) | JPA 표준으로 표현할 수 없다 |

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

❌ 위 경우가 아닌 update·delete·잠금 조회를 native로 쓴다.

## 6. 대상이 없을 때 (영향 행 0건)

사용자 API(관리자 화면이 부르는 수정·삭제)에서 대상이 없으면 0건으로 조용히 끝내지 않는다. `ApplicationException`을 던지고 `GlobalExceptionHandler`가 `FailResponse`로 바꾼다. 화면은 이 응답의 `message`를 오류 알림으로 보여준다(FE는 `window.alert` 대신 공통 알림을 쓴다).

| 상황 | 코드 | 상태 | message 예 |
|---|---|---|---|
| 삭제할 대상이 없음(이미 삭제됨 포함) | `<DOMAIN>_DELETE_FAILED` | 404 | "이미 삭제된 파일입니다." |
| 수정할 대상이 없음(조회 결과 없음, 영향 행 0건) | `<DOMAIN>_UPDATE_FAILED` | 404 | "수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다." |
| 대상은 있지만 다른 사용자가 먼저 바꿈(동시 편집) | 기존 충돌 코드 | 409 | 기존 문구 |

- 하드 삭제라 "원래 없던 id"와 "이미 삭제된 id"를 구별할 수 없다. 둘 다 위 코드로 응답한다.
- 단순 조회 API의 대상 없음은 기존 `<DOMAIN>_NOT_FOUND`(404)를 쓴다.
- 새 코드는 [API 계약](../../../../docs/project/backend/01-api-contract.md)의 해당 엔드포인트 오류 목록과 Swagger `@ApiResponse`에 함께 적는다.

아래 예시는 대상 없음 처리만 보인다. 실제 수정·삭제 API는 대상을 잠그고 상태·동시 편집을 검사한 뒤 바꾼다. `rename`은 실제 코드와 같은 순서이고, `removeFile`은 잠금과 상태 검사(DRAFT, 추출 진행 중, 출처로 쓰는 청크)를 줄였다.

```java
// 삭제: 대상이 없으면 삭제 실패(잠금·상태 검사는 생략)
@Transactional
public void removeFile(Long postId, Long fileId) {
    PostFile file = postFileRepository.findByIdAndPostId(fileId, postId)
            .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_FILE_DELETE_FAILED));
    postFileRepository.delete(file);
}

// 수정: 잠근 뒤 대상이 없으면 수정 실패. 그다음 상태·동시 편집을 검사한다
@Transactional
public PostResponse rename(Long postId, PostTitleRequest request) {
    Post post = postRepository.findWithLockById(postId)
            .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_UPDATE_FAILED));
    post.requireDraft();                                  // DRAFT가 아니면 409
    post.requireUnchangedSince(request.updatedAt());      // 그사이 바뀌었으면 409
    post.rename(request.title());
    return PostResponse.from(postRepository.saveAndFlush(post));
}

// 벌크 수정: 영향 행이 0건이면 수정 실패(changeStatus는 2절의 예시 메서드로, 실제 코드에는 없다)
int changed = postRepository.changeStatus(ids, PostStatus.ARCHIVED, now);
if (changed == 0) {
    throw new ApplicationException(PostExceptionCode.POST_UPDATE_FAILED);
}
```

```java
// ❌ 사용자 API에서 0건을 성공으로 넘긴다: 화면은 성공으로 알지만 아무것도 바뀌지 않았다
postRepository.changeStatus(ids, PostStatus.ARCHIVED, now);
return;
```

Worker 내부의 0건은 예외로 바꾸지 않는다.

| 쿼리 | 0건의 뜻 | 처리 |
|---|---|---|
| 소유권 조건부 update(`changeState` 등) | 다른 Worker가 Job을 가져갔다 | `false`를 돌려주고 Worker가 작업을 그만둔다 |
| 정리 기록 멱등 삭제(`deleteByPostId`) | 다른 트랜잭션이 이미 지웠다 | 그대로 끝낸다. 예외를 던지면 발행 전환이 롤백된다 |
