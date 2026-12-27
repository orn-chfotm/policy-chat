# 리뷰: 게시글 삭제·복제 확인창 (post-delete)

- task: `post-delete`
- 대상: `develop-post-delete` `f5a0a72b520b05937470d07a7a23db0b66b382e1` (기준 `develop` `293905d`, `git diff develop...develop-post-delete`)
- 시작·종료 때 `git rev-parse develop-post-delete`가 지시서 값과 같았다. `git status --porcelain`에는 `docs/` 아래 추적하지 않는 파일(디자인 B/C 캡처, CTO 제안 result.json, .DS_Store)만 있고 코드 변경은 없다.
- 결론: **통과**. 필수 지적 0건, 권장 4건.

## 1. 검증 증거 재사용

- PL 통합 검증은 `1133304`(PA1 병합)에서 했다. `1133304..f5a0a72`의 변경은 `docs/reports/pl/2026-12-27-post-delete.md` 하나뿐이라 코드 상태가 같다. 따라서 PL 결과를 재사용하고 다시 실행하지 않았다.
  - BE `./gradlew build` 종료 0, 283건 0 실패 4 스킵(Ollama live)
  - FE `npm test` 118 통과, `typecheck` 0, `build` 0(`BE_INTERNAL_URL` 지정)
  - compose: V3 적용, 204/404/409, 공유 원본 유지와 단독 원본 삭제 확인
- 테스트 보완 3회(PostDeleteApiTest 155행 1→3, IndexingConsistencyTest의 index_cleanups 단언 교체)는 사용자가 승인했다. diff 범위가 승인 내용과 같다.

## 2. 정확성

### V3 마이그레이션
- 제약 이름 `index_cleanups_board_id_post_id_fkey`, `posts_source_post_id_fkey`는 V1·V2에서 이름 없이 만든 FK의 PostgreSQL 기본 이름과 같다. compose에서 적용 성공도 확인했다.
- `index_cleanups`가 `boards`만 참조하는 것은 데이터 모델 1절과 D-32, 03-indexing 7절에 맞다. `source_post_id ON DELETE SET NULL`은 4절과 맞다. `v3ReplacedForeignKeysWithExpectedNamesAndRules` 테스트가 이름과 규칙을 확인한다.

### 삭제 순서와 FK
- 추출 Job → 출처 → 연관 → 청크 → 파일 기록 → 글 순서다. `parse_jobs → post_files`, `post_chunk_sources → post_chunks/post_files`, `chunk_relations → post_chunks`, `indexing_jobs → posts` FK를 모두 만족한다. 청크 부모 FK는 deferrable이라 글 단위 일괄 삭제에 문제가 없다.
- `clearAutomatically` 벌크 삭제 뒤에 영속성 컨텍스트가 비지만, 그 뒤에 쓰는 `deleteById`는 다시 조회하고 같은 트랜잭션이 잠근 행이라 안전하다.

### 잠금·409 검사 순서
- `findBoardIdById`(projection, Entity를 올리지 않음) → 게시판 잠금 → `activePostId` 검사 → 색인 진행 검사 → 색인 Job 삭제 → 글 잠금(없으면 `POST_DELETE_FAILED`) → 추출 진행 검사 → 삭제 순서다. 계약 표의 검사 순서(발행 중 → 색인 → 추출)와 데이터 모델 6절 1~10단계와 같다. 409이면 롤백으로 아무것도 지우지 않는다.
- 활성 포인터 검사는 잠금 뒤 `boardService.get`이 잠금으로 올린 최신 Entity를 읽는다.
- 진행 중 색인 Job은 게시판을 잠그는 발행 요청·재시도로만 생기고, 업로드·추출 Job 생성은 글 잠금 뒤에 검사되므로 검사와 삭제 사이에 새로 생기지 않는다.
- 복제와의 겹침: 복제는 원본 글 잠금 뒤 새 글을 insert하며 `boards` 행에 KEY SHARE를 건다. 삭제는 게시판 잠금을 쥔 채 글 잠금을 기다린다. `copyFirstKeepsCopyAndSharedFile`이 실제 PostgreSQL에서 이 순서를 재현했고 교착 없이 통과했다(권장 R-4 참고).
- 복제본의 `ON DELETE SET NULL` 갱신은 복제본 행을 잠그지만, 복제본을 잠그는 다른 요청(편집·복제)은 게시판이나 원본 글을 기다리지 않아 순환이 없다.

### 커밋 뒤 파일 삭제와 공유 원본
- `PostDeletionService`는 트랜잭션이 없고 `PostService.delete`(프록시, `@Transactional`)가 커밋한 뒤 `PostFileCleaner`를 부른다. 커밋 실패면 예외가 올라가 파일을 지우지 않는다.
- `PostFileService.deleteAll`은 이 글의 행을 지운 뒤 같은 `storage_key`의 다른 행이 없는 키만 돌려준다. 복제는 원본 글 잠금으로 직렬화된다. 복제본 파일 삭제와 겹쳐 둘 다 남기는 경우는 문서가 허용한다.
- `PostFileCleaner`는 `UncheckedIOException` 등 `RuntimeException`을 WARN(`storageKey`만)으로 남기고 다음 파일을 계속 지운다. 기존 파일 삭제 API와 업로드 실패 정리도 같은 bean을 써서 계약(204+WARN, 원래 오류 유지)과 맞다. `PostDeleteFileFailureTest` 3건이 확인한다.

### 정리 기록
- 색인 Job을 지운 경우에만 `insert ... on conflict (post_id) do nothing`으로 바로 지울 기록을 만든다. 이미 있으면 `due_at`을 유지한다. 정리 Worker가 같은 기록을 지우는 중이면 insert가 기다렸다가 새 행을 넣고, 다시 정리해도 결과가 같다. 03-indexing 7절과 맞다. `createsCleanupRecordDueNow…`, `keepsDueAtOfExistingCleanupRecord`, `createsNoCleanupRecordWhenPostNeverHadIndexingJob`, `cleanupWorkerRemovesEsDocumentsOfDeletedPost`가 확인한다.

### FE
- 삭제 확인창 제목·설명·`ARCHIVED` 추가 문구·확인 버튼 "삭제"·`isDestructive`, 성공 알림 문구, 발행 중 비활성(`aria-disabled`+안내), 요청 중 비활성이 01-admin 2절과 같다.
- 편집 화면은 `router.replace('/boards/{boardId}')`, 목록은 `router.refresh()`다. 409·404 코드는 `code`로 나눠 `message`를 오류 알림으로 보이고, 나머지는 `handleRequestError`로 넘긴다(오류 처리 규칙 2·4).
- 복제 확인창 문구가 D-33과 같다. 취소하면 요청하지 않는다.
- 감시기: 404이면 감시를 빼고 캐시를 비운다(알림 없음). 같은 글의 다른 Job이 이미 끝나 있으면 알림 없이 빼는 분기(R10-1)가 추가됐다.

## 3. 보안
- 경로 변수는 `Long`이고 쿼리는 모두 바인딩 파라미터다. 파일 경로는 DB의 `storage_key`만 쓴다. 로그는 `storage_key`만 남기고 본문·예외 객체를 남기지 않는다. FE는 Axios 오류 객체를 로그에 남기지 않는다. 문제 없음.

## 4. 아키텍처·규칙
- 의존 방향: `post`가 `ParsingJobEraser`·`PostIndexingRecords`를 선언하고 `parsing`·`indexing`이 구현한다. 삭제 API는 `post` controller다. 01-stack-and-structure 2절과 같다.
- 직접 쿼리: 벌크 삭제 `@Query`와 `ON CONFLICT` native에 사유 주석이 있다(D-30). 예외 코드 enum·Swagger(204/404/409)가 계약과 같다(`OpenApiTest`).
- FE: API 호출은 `post.api.ts`, 요청은 `useDeletePost` 훅과 `useRequest`, 조건부 클래스는 `cn`. 디렉터리·이름 규칙과 맞다.
- 디자인: A안(헤더 복제 옆, 목록 행 복제 옆, outline·sm, 빨간 글자·테두리, 휴지통 아이콘, `DRAFT`는 삭제만)과 같다.
- `.claude/hooks/steps/design.js`의 macOS 브라우저 경로 추가와 README 문구는 공통 하네스 범위의 변경이고 프로젝트 전용 내용이 아니다.

## 5. 지적

| # | 심각도 | 위치 | 내용 | 수정점 |
|---|---|---|---|---|
| R-1 | 권장 | `policy-chat-backend/src/test/java/com/easypolicy/indexing/PostDeleteConcurrencyTest.java:18` | `docs/project/quality/02-test.md` 23행과 PM B-11은 삭제와 발행 전환·게시판 상태 변경의 겹침도 실제 PostgreSQL로 확인한다고 적었다. 테스트는 발행 요청·재시도·같은 글 삭제·복제·업로드만 있다. 코드상으로는 두 경우 모두 게시판 잠금으로 직렬화되고 발행 전환은 `VERIFYING` 409로 막혀 결함은 없다 | 다음 작업에서 `queuedOnBoard` 방식으로 삭제와 `PATCH /api/boards/{id}/status`, 삭제와 발행 전환(`VERIFYING` Job) 겹침 테스트를 추가하거나, 02-test.md 문구를 실제 범위에 맞춘다 |
| R-2 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/parsing/service/ParseJobService.java:84` | `deleteAll`이 `@Transactional`(REQUIRED)이다. 같은 삭제 흐름의 다른 메서드(`ChunkService`·`PostFileService`·`PostIndexingRecordService`)는 `MANDATORY`이고, 인터페이스 주석은 진행 중 Job이 없을 때만 부른다고 한다. 단독 호출되면 검사 없이 지운다 | `@Transactional(propagation = Propagation.MANDATORY)`로 맞춘다 |
| R-3 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/post/repository/PostChunkRepository.java:14`, `PostChunkSourceRepository.java:16` | 주석 조사 오류 "청크을", "출처을" | "청크를", "출처를" |
| R-4 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/post/service/PostService.java:178` | 삭제(게시판 잠금 → 글 잠금 대기)와 복제(글 잠금 → 새 글 insert의 `boards` KEY SHARE)가 교착하지 않는 것은 게시판 잠금(`PESSIMISTIC_WRITE`)이 KEY SHARE와 충돌하지 않는 잠금 모드로 나가는 데 달려 있다. 지금은 `copyFirstKeepsCopyAndSharedFile`이 통과해 확인됐지만 그 전제가 코드와 문서에 적혀 있지 않다 | `BoardQueryRepositoryImpl.findWithLock` 또는 데이터 모델 6절에 이 전제를 한 줄 적어, 잠금 모드나 Hibernate 방언을 바꿀 때 회귀를 알아차리게 한다 |

필수 지적 없음.
