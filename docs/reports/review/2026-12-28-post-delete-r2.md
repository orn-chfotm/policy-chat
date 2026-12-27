# 리뷰: 게시글 삭제 재리뷰 (R-1~R-4 반영)

- 대상: `develop-post-delete` `08b5594dd967e5489b9855c7b979e13b0f6c394e`. 기준 `develop` `293905d`
- 직전 리뷰: [2026-12-28-post-delete.md](2026-12-28-post-delete.md)(f5a0a72 통과, 권장 R-1~R-4)
- 이번 변경: `3503bd9..08b5594` = `5b35c9b`(test), `c06764c`(fix), 병합 `4b52685`, PL 보고 `08b5594`(문서만)
- 판정: **통과**. 필수 지적은 없고 권장 지적이 2건이다.

## 1. 최종본 확인

- 시작할 때와 끝낼 때 모두 `git rev-parse develop-post-delete`가 `08b5594dd967e5489b9855c7b979e13b0f6c394e`였다. 지시서 값과 같다.
- `git status --porcelain`에는 추적하지 않는 파일만 있다. `docs/artifacts/design/post-delete/*`, `docs/project/ai/.DS_Store`, `docs/reports/cto/proposals/*/result.json`이다. 코드 변경은 없다.
- `git diff 4b52685 08b5594`는 `docs/reports/pl/2026-12-27-post-delete.md` 하나뿐이다. 그래서 PL이 `4b52685`에서 남긴 빌드 결과를 최종본의 증거로 쓸 수 있다.

## 2. 검증 증거 (재사용)

- PL 로그 `/private/tmp/claude-501/s/310034536487/scratchpad/build-4b52685.log`(00:59)는 `BUILD SUCCESSFUL`로 끝난다.
- `policy-chat-backend/build/test-results/test/TEST-com.easypolicy.indexing.PostDeleteConcurrencyTest.xml`(00:59:12)의 결과는 tests=11, failures=0, errors=0, skipped=0이다. 새 테스트 4개가 모두 들어 있다.
- 코드 상태가 같고 증거가 빠진 것도 없어서 다시 실행하지 않았다(작업 흐름 9절).
- FE는 바뀌지 않았다.

## 3. R-1~R-4 반영 확인

| 지적 | 결과 | 확인 내용 |
|---|---|---|
| R-1 | 해결 | 새 테스트 4개가 02-test.md 23행과 B-11의 빠졌던 두 경우를 다룬다. 하나는 "발행 전환" 겹침이고 다른 하나는 "게시판 상태 변경" 겹침이다. 아래 4절 참고 |
| R-2 | 해결 | `ParseJobService.deleteAll`(`ParseJobService.java:85`)을 `@Transactional(propagation = Propagation.MANDATORY)`로 바꿨다. 아래 5절 참고 |
| R-3 | 해결 | `PostChunkRepository.java:14`는 "청크를"로, `PostChunkSourceRepository.java:16`은 "출처를"로 고쳤다 |
| R-4 | 해결 | `BoardQueryRepositoryImpl.java:21-22`에 주석을 달았다. 내용은 `for no key update`와 FK KEY SHARE가 충돌하지 않는다는 전제, 그리고 잠금 모드나 방언을 바꾸면 다시 확인하라는 것이다. 사용하는 `hibernate-core-7.4.15.Final`의 `PostgreSQLDialect`에 `" for no key update"` 문자열이 있다. 이는 데이터 모델 문서 6절(145행)과 PM C-2와도 맞다 |

## 4. 새 테스트의 대기 조건과 단언

### `deleteAndPublishSwitchNeverActivateDeletedPost` (`overlapped`)

- `overlapped`의 동작
  - 테스트 연결로 `boards` 행을 `for update`로 잠근다.
  - 두 작업을 보낸 뒤 `lockWaiters() >= 2`가 될 때까지 기다리고, 그다음 rollback한다.
  - 대기 조건이 채워지지 않으면 10초 시간 초과로 실패한다. 그래서 어느 한쪽이 잠금을 거치지 않고 끝나는 경우가 통과로 오인되지 않는다. 기존 `concurrently`는 "하나라도 끝나면" 진행하므로, 이 helper가 더 엄격하다.
- 두 작업이 정말 게시판 잠금에서 기다리는지 확인했다.
  - `PostService.delete`는 `findBoardIdById`(잠금 없음) 다음에 `boardService.lock`을 부른다.
  - `IndexingExecutionService.complete`(`@Transactional`)는 첫 줄에서 `boardService.lock`을 부른다.
  - `PESSIMISTIC_WRITE`(`for no key update`)는 테스트의 `for update`와 충돌한다. 따라서 대기 수 2는 두 작업이 모두 게시판 행에서 기다린다는 뜻이다.
- 두 순서 모두에서 단언이 맞다.
  - 삭제가 먼저면 VERIFYING Job이 있어 409 `POST_INDEXING_IN_PROGRESS`가 나고 아무것도 바뀌지 않는다. 그 뒤 전환은 true다.
  - 전환이 먼저면 글이 활성이 되어 삭제는 409 `POST_PUBLISHED_NOT_DELETABLE`이다.
  - 그래서 "삭제 409, 전환 true, 글 1건, 활성 글 = postId, PUBLISHED, Job SUCCESS"는 두 순서에서 모두 성립한다.
  - B-11의 "삭제된 글이 활성 글이 되지 않는다"와 "나중 쪽은 계약된 409"를 충족한다.
- 순서별 오류 코드는 순서를 고정한 두 테스트가 확인한다. `deleteBeforePublishSwitchIsRejectedAsIndexingInProgress`는 Job이 VERIFYING으로 남고 활성 글이 없는 상태를 본다. `deleteAfterPublishSwitchIsRejectedAsPublishedNotDeletable`도 있다.
- `insertJob`은 VERIFYING이면 owner `test-worker`, fence 3, 모델 `bge-m3@sha256:fixed`로 넣는다. 이 값은 `ClaimedJob` 인자와 같아서 `lockOwned`가 통과한다.

### `deleteAndBoardStatusChangeBothSucceedInTurn` (`concurrently`)

- `BoardService`의 상태 변경은 `findWithLock(boardId, BOARD_UPDATE_FAILED)`로 게시판을 잠근다(`BoardService.java:38`). 두 요청은 게시판 잠금으로 직렬화된다.
- API 계약은 `PATCH /api/boards/{id}`가 "게시글과 검색에는 영향 없음"이라고 한다. 삭제도 게시판 상태를 검사하지 않는다. 그래서 둘 다 성공(204, 200)하는 것이 계약에 맞다. B-11의 "나중 쪽은 계약된 오류"는 서로 충돌하는 요청에 해당하는 말이고, 이 조합에는 해당하지 않는다.
- 단언(INACTIVE 반영, 글 행 0건)은 순서와 관계없이 성립한다.
- 이 테스트는 기존 `concurrently`를 쓰므로 한쪽이 먼저 끝나면 겹침 없이 진행할 수 있다. 다만 두 요청 모두 게시판 잠금을 지나야 하고 5라운드를 돌기 때문에 결함으로 보지 않는다.

## 5. `deleteAll` MANDATORY 호출 경로

- `ParsingJobEraser.deleteAll`을 구현하는 곳은 `ParseJobService` 하나다.
- 이 메서드를 부르는 곳은 `PostService.java:194` 하나이고, `@Transactional`인 `delete` 안에 있다.
- 테스트 코드에서 `parseJobService.deleteAll`이나 `ParsingJobEraser`를 직접 부르는 곳은 없다.
- `ParseJobService.java:79`의 `parseJobRepository.deleteAll(jobs)`는 Spring Data 메서드라서 해당하지 않는다.
- 결론: MANDATORY 때문에 단독 호출로 실패하는 경로는 없다. 빌드 287건도 통과했다.

## 6. 정확성·보안·아키텍처

- 정확성: 운영 코드에서 바뀐 것은 전파 속성 하나와 주석뿐이다. 동작은 그대로이고 새 결함은 없다.
- 보안: 해당 없음. 입력, 권한, 로그, 외부 연동이 바뀌지 않았다.
- 규칙
  - 주석은 한글이다.
  - 식별자는 영어다.
  - `@Query` 주석 형식은 그대로다.
  - 테스트는 실제 PostgreSQL(Testcontainers)로 실행된다.
- 디자인 채택안: 없음(`design: none`).

## 7. 지적

| ID | 심각도 | 위치 | 내용 | 수정점 |
|---|---|---|---|---|
| R2-1 | 권장 | `policy-chat-backend/src/test/java/com/easypolicy/indexing/PostDeleteConcurrencyTest.java:88` | 겹침 테스트는 삭제 결과를 `statusOf(...)`로 상태 코드만 확인한다. 409 오류 코드가 계약된 두 가지(`POST_INDEXING_IN_PROGRESS`, `POST_PUBLISHED_NOT_DELETABLE`) 중 하나인지는 보지 않는다. 다른 409(예: `POST_PARSING_IN_PROGRESS`)가 나와도 통과한다 | `ResultActions`를 그대로 받아 `$.code`가 두 값 중 하나인지 단언한다 |
| R2-2 | 권장 | `policy-chat-backend/src/test/java/com/easypolicy/indexing/PostDeleteConcurrencyTest.java:6-7` | `import static org.awaitility...`가 빈 줄 뒤에 따로 있다. 다른 테스트(`ApiTest`, `IndexingTestSupport`)는 정적 import를 알파벳 순으로 한 묶음에 둔다 | `org.assertj` 다음, `org.springframework` 앞으로 옮기고 빈 줄을 없앤다 |

필수 지적은 없다.
