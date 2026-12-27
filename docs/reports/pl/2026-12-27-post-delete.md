# 게시글 삭제·복제 확인창 통합 보고 (post-delete)

- task: `post-delete` / 통합 브랜치: `develop-post-delete` (develop 293905d 기준, 시작 HEAD b3cbc97)
- design: `post-delete` (A안 채택, `docs/artifacts/design/post-delete/selection.json`). 채택안 PNG 커밋 94bd834
- 기준: `docs/reports/pm/2026-12-27-post-delete.md`(8절 우선), D-32·D-33, API 계약·데이터 모델 6절·색인과 발행 7절·관리자 웹 문서(b3cbc97)

## 1. 작업 분리

| PA | 브랜치 | 범위 | TDD | 사유 |
|---|---|---|---|---|
| PA1 | `develop-post-delete-PA1` | BE: V3 마이그레이션, `DELETE /api/posts/{id}`, post 선언 interface의 parsing·indexing 구현, 커밋 뒤 파일 삭제 bean(기존 파일 삭제 API·업로드 실패 정리 포함), Swagger | `test` → PL 확인 → `implement` | DB 마이그레이션(필수 리뷰 대상), 잠금 순서·색인 Job·정리 기록과 얽힌 동시성 |
| PA2 | `develop-post-delete-PA2` | FE: 삭제 버튼(목록 행·편집 헤더), 삭제 확인창, 복제 확인창, 감시기 404 처리와 R10-1 | `integrated` | 사전 검토 대상 아님. 계약 확정(01-api-contract) |

- 병렬: API 계약이 확정돼 있어 PA1·PA2를 동시에 시작한다. 공유 파일 없음(BE·FE 폴더 분리).
- 공유 파일 소유: Flyway `V3__delete_post.sql`은 PA1만. `build.gradle.kts`·`global/`·`package.json` 변경 없음이 원칙(필요하면 보고).
- 검증 실행자: PA1은 PA1 worktree의 Gradle(Testcontainers), PA2는 PA2 worktree의 vitest/tsc/next build. 통합 후 PL이 메인 작업 폴더에서 실행. 로컬 compose 확인은 PA1 테스트가 끝난 뒤(도커 자원 겹침 방지).
- 제외: R10-2(FE `data/01-fetch.md` 규칙 예시)는 보호 경로라 이 태스크에서 고치지 않는다.

## 2. 진행 기록

| 시각(KST) | 역할 | 구간 | 내용 |
|---|---|---|---|
| 2026-12-27 21:41 | PL | 시작 | 작업 분리, 채택안 PNG 커밋, PA1(test)·PA2(integrated) 호출 |
| 2026-12-27 21:45 | PA2 | 구현·검증 | ✅ 성공(hook 21:45:40). 6399d99. red e02fb7f(26 실패) → 보완 b164d65(선택자·타입, 단언 불변) → 구현 6399d99. PL이 diff와 A.png 대조: 헤더 오른쪽 복제·삭제 나란히, 빨간 outline, 휴지통 아이콘, PUBLISHED title+aria-disabled |
| 2026-12-27 21:49 | PA1 | 테스트 단계 | ⏸ 보류(hook 21:49:13, 정상 red 대기). d5675f9, 33개 중 31 실패 |
| 2026-12-27 21:55 | PL | 테스트 검토 | 아래 3절. 보완 필요 → worktree 정리(clean 확인, 브랜치 보존) 후 test 단계 재호출(테스트 보완 1회 사용) |

## 3. PA1 테스트 사전 검토 (d5675f9)

| 항목 | 결과 |
|---|---|
| ① 실행 결과·실패 원인 | `gradlew test --tests 'com.easypolicy.indexing.PostDelete*' --tests OpenApiTest` 종료 1, 31 실패 모두 단언(골격 204) 또는 잠금 대기 조건(골격이 잠그지 않음). 컴파일 오류 없음. 재실행 안 함(증거 충분) |
| ② 커밋 구성 | 테스트 5파일 + 골격(예외 코드, controller 경로, 빈 service). 구현 없음 |
| ③ 수용 기준별 테스트 | B-1~B-14 대응 테스트 있음 |
| ④ 필수 대상 | 200/404/409, 직접 쿼리 결과(V3 FK), 동시성 실제 PostgreSQL |
| ⑤ 계약 응답 형식 | 204 본문 없음, 404 POST_DELETE_FAILED, 409 세 코드, Swagger |
| ⑥ 기대값 타당성 | **결함**: `noRows()`가 `index_cleanups`=0을 요구한다. 03-indexing 7절·D-32는 색인 Job이 있던 글을 지우면 정리 기록을 남긴다. 색인 Job을 넣은 글에 `noRows()`를 쓰는 `deletesApprovedPostEvenWhenIndexingFailed`, `deletesAllChildRowsAndKeepsOtherPosts`, `twoDeletesOfSamePostGiveOneSuccessAndOneDeleteFailed`, `deleteAndRetryEndInEitherContractedOrder`(204 경로)는 `createsCleanupRecordDueNowWhenPostHadIndexingJob`과 동시에 만족할 수 없다. PM B-6의 `index_cleanups` 0건은 이후 승인된 D-32/03-indexing 7절이 우선 |

### 보완 확인 (4f3c11d)

- diff는 테스트 3파일, 14+/4-. `noRowsWithCleanups(n)` 추가, 색인 Job이 있던 4곳만 1건으로 바꿈. 다른 기대값·단언 변경 없음. ⑥ 해소.
- red3: `./gradlew test --tests '*PostDeleteApiTest' '*PostDeleteConcurrencyTest' '*PostDeleteFileFailureTest' '*OpenApiTest'` 종료 1, 33 중 31 실패(단언). 로그 scratchpad/red3.log. PL 재실행 안 함.
- 테스트 컨텍스트는 `indexing.enabled: false`라 정리 Worker가 비동기로 기록을 지우지 않는다(정리 기록 단언 안정).
- 이후 테스트 diff 기준 커밋: 4f3c11d. 테스트 보완 1회 사용(남은 0).

| 시각(KST) | 역할 | 구간 | 내용 |
|---|---|---|---|
| 2026-12-27 21:52 | PA1 | 테스트 보완 | ⏸ 보류(hook 21:52:40, 정상 red). 4f3c11d |
| 2026-12-27 21:58 | PL | 재호출 | worktree clean 확인·제거 후 implement 재호출(resume 4f3c11d) |
| 2026-12-27 21:57 | PA1 | 구현 | ⏸ 보류(hook 21:57:47). 285d3f4(WIP, src/main 20파일). 대상 테스트 46 중 45 통과, 1 실패(green1.log) |
| 2026-12-27 22:00 | PL | 보류 판단 | 테스트 보완 한도(1회) 소진 → 사용자 결정 요청. PA1 worktree·브랜치 보존 |

## 4. PA1 보류 사유 (사용자 결정 필요)

- 실패: `PostDeleteApiTest.deletesAllChildRowsAndKeepsOtherPosts` 155행 `assertThat(target0.get("post_chunk_sources")).isEqualTo(1)` → 실제 3. 삭제 호출 **전** 준비 상태 단언이다.
- 원인(PL 확인): 기존 `ChunkService.saveTree`가 출처를 지정하지 않은 청크마다 MANUAL 출처를 만든다. `richPost`의 청크 3개 중 2개(그룹·공통 규칙)가 출처 없음 → PDF 1 + MANUAL 2 = 3. 구현과 무관한 테스트 기대값 결함이며 PL 사전 검토(⑥)에서 놓쳤다.
- 수용 기준 영향 없음: 삭제 뒤 0건 단언, 다른 글 보존 단언은 그대로다. 수정은 155행 기대값 1 → 3 한 줄.
- 규칙: 테스트 보완은 작업 단위당 1회(4f3c11d에서 사용). 02-workflow 7절·8절에 따라 추가 보완은 사용자 지시가 필요하다.
- 요청 결정: 155행 기대값을 3으로 고치는 2회째 테스트 보완 승인 여부. 승인되면 PL이 PA1을 재개(테스트 보완 커밋 → `./gradlew build` 전체 → 구현 커밋 정리)한 뒤 병합·통합 검증·로컬 compose 확인을 진행한다.
- 참고: PA1이 repository 메서드 일괄 추가에 Bash `python3` heredoc을 한 번 썼다고 자진 보고. 결과 diff 이상 없음.

## 5. 2회째 테스트 보완(사용자 승인 2026-12-27)과 재보류

| 시각(KST) | 역할 | 구간 | 내용 |
|---|---|---|---|
| 2026-12-27 23:49 이전(미측정) | PL | 재호출 | 기존 worktree clean 확인·제거(브랜치 보존), 새 격리 worktree로 implement 재호출(resume 285d3f4) |
| 2026-12-27 23:52 | PA1 | 보완·검증 | ⏸ 보류(hook 23:52:54). f08f50b(155행 1→3 + 주석 1줄). 대상 4클래스 종료 0. `./gradlew build` 종료 1, 283 중 1 실패, 4 스킵 |
| 2026-12-27 23:53 이후(미측정) | PL | 보류 판단 | 아래. 병합·통합 검증·compose 확인 미착수. 대기 원인: 사용자 결정 |

- 실패: `IndexingConsistencyTest.databaseRejectsForeignBoardAndDuplicateKey` 37~39행. `index_cleanups`에 다른 게시판 `board_id`로 insert하면 예외를 기대한다(V2 복합 FK 전제).
- PL 확인: V3가 복합 FK를 `board_id → boards` 단독 FK로 바꾼 것은 승인된 데이터 모델(`docs/project/database/postgresql/01-data-model.md` 19·68~69행, D-32: 글을 지운 뒤에도 남아야 하므로 `posts`를 참조하지 않는다)과 일치한다. 구현 결함이 아니라 기존 테스트가 대체된 제약을 단언하는 것이다. 구현을 되돌리는 선택지(복합 FK 유지)는 D-32와 충돌해 불가.
- 테스트 보완 한도 초과(3회째, 기존 테스트 단언 변경)이므로 사용자 결정이 필요하다. PL 권고: 37~39행을 "존재하지 않는 `board_id`는 거부"로 바꾼다(다른 게시판 조합 거부 단언 제거, FK 존재 검증으로 대체). 같은 테스트의 index_jobs 복합 FK 단언(35~36행)과 중복 키 단언(40~42행)은 유지.
- PA1 브랜치 `develop-post-delete-PA1`(f08f50b), worktree `worktrees/agent-ab7512340270a7658` clean, 보존. 자동 수정 0회 사용.

## 6. 3회째 테스트 보완(사용자 승인 2026-12-28)과 통합

| 시각(KST) | 역할 | 구간 | 내용 |
|---|---|---|---|
| 2026-12-28 00:06 이전(미측정) | PL | 재호출 준비 | 이전 PA1 worktree는 자동 정리로 이미 없었고, `develop-post-delete-PA1` 브랜치도 함께 사라져 있었다. 커밋 f08f50b가 남아 있어 같은 해시에 브랜치를 다시 만들었다(내용 손실 없음). 원인은 미확인 |
| 2026-12-28 00:08 | PA1 | 보완·검증 | ✅ 성공(hook 00:08:15). cb6b3a4. `./gradlew build` 종료 0, 283 중 279 통과, 0 실패, 4 스킵(OllamaEmbeddingLiveTest) |
| 2026-12-28 00:09~00:13 | PL | 병합·검증 | 아래 |

- 보완 diff(f08f50b→cb6b3a4): `IndexingConsistencyTest` 1파일, 2+/1-. `index_cleanups` insert의 board_id를 `otherBoard`에서 `Long.MAX_VALUE`로 바꾸고 주석 1줄을 달았다. 35~36행과 40~42행은 그대로. 승인 범위와 일치한다.
- 테스트 커밋 순서: d5675f9 → 4f3c11d → 285d3f4(구현, 테스트 파일 없음) → f08f50b → cb6b3a4. 마지막으로 확인한 테스트 커밋(cb6b3a4) 뒤에는 테스트 diff가 없다. WIP 285d3f4는 rebase하지 않고 그대로 두었고, 병합 커밋 메시지로 정리했다.
- 보호 경로: PA1 diff(b447e30...cb6b3a4)는 모두 `policy-chat-backend/src/` 아래다. 빌드 설정, 폴더 규칙 문서, docs, 하네스 폴더는 변경하지 않았다. `global/`은 `OpenApiTest.java`(테스트) 하나만 바뀌었다.
- 병합: `1133304 merge: develop-post-delete-PA1`. 충돌 없음.

### 통합 검증 (1133304, 메인 작업 폴더)

| 명령 | 종료 | 결과 |
|---|---|---|
| `policy-chat-backend: ./gradlew build` | 0 | 283 tests, 0 failures, 0 errors, 4 skipped |
| `policy-chat-admin-frontend: npm test` | 0 | 20 files, 118 passed |
| `npm run typecheck` | 0 | - |
| `npm run build` | 1 → 0 | 처음에는 셸에 `BE_INTERNAL_URL`이 없어 rewrite 설정 오류가 났다(코드 문제 아님). `BE_INTERNAL_URL=http://localhost:8080`을 주고 다시 실행해 통과 |

### 로컬 compose 확인 (OLLAMA_NO_CLOUD=1, backend·admin 재빌드)

- Flyway: V3 `delete post` 적용(success t). 로그에 `now at version v3`.
- 테스트용 게시판 3(`삭제검증-임시`)에서 진행했다. 게시판 1·2의 활성 글과 글 수(7·3)는 그대로다.

| 확인 | 결과 |
|---|---|
| 파일 없는 DRAFT 12 삭제 | 204 |
| 12 재삭제 | 404 `POST_DELETE_FAILED` "이미 삭제된 게시글입니다." |
| PDF 업로드(11) → 추출 SUCCEEDED → 복제(13, source_post_id=11, 같은 storage_key) → 원본 11 삭제 | 204. 13의 `source_post_id` null. 11의 청크·파일·추출 Job 0건. 공유 원본 파일은 남음 |
| DB로 게시판 3의 `active_post_id`를 13으로 지정한 뒤 13 삭제 | 409 `POST_PUBLISHED_NOT_DELETABLE`. 13 유지 |
| 활성 해제 후 13 삭제 | 204. `/data/files/<storage_key>` 삭제 확인 |

- 남은 것: 빈 테스트 게시판 3이 남아 있다. 게시판 삭제 API가 없다.
- 브라우저 확인(목록·편집 화면 삭제 버튼, 확인창, 감시기)은 사용자 검수로 넘긴다.

### 정리

- PA1 worktree를 제거했다(clean 확인). `develop-post-delete-PA1`과 남아 있던 `worktree-agent-*` 5개 브랜치는 `git branch -d`로 지웠다. 모두 병합된 브랜치이고 원격에는 올리지 않았다.
- 대기·재호출 원인: 테스트 기대값 결함 2건(155행, IndexingConsistencyTest)마다 사용자 결정을 기다렸다. 대기 시간은 측정하지 않았다.

## 7. Reviewer 권장 지적 R-1~R-4 반영 (사용자 결정 2026-12-28)

- 기준: `docs/reports/review/2026-12-28-post-delete.md` 5절. 리뷰 대상 f5a0a72, 리뷰 시작 HEAD 3503bd9. 사용자는 4건을 이 브랜치에서 모두 고치기로 했고, 브라우저 검수는 끝났다.
- 작업 분리: PA3 하나(`develop-post-delete-PA3`, BE). `test-first: integrated`, `design: none`. 필수 리뷰 대상(마이그레이션·보안·하네스)이 없는 후속 수정이라 기존 PM 기획을 재사용했다.

| 시각(KST) | 역할 | 구간 | 내용 |
|---|---|---|---|
| 2026-12-28 00:20 | PL | 시작 | 지시서 작성, PA3 호출 |
| 2026-12-28 00:21~00:41 | PA3 | 구현·검증 | ✅ 성공(hook 00:41:06). 5b35c9b(test) → c06764c(fix) |
| 2026-12-28 00:41 이후~00:59 (세부 미측정) | PL | 병합·검증·보고 | 아래 |

### PA3 결과 확인

- R-1 `PostDeleteConcurrencyTest` 테스트 4개를 추가했다. 실제 PostgreSQL(Testcontainers)에서 실행한다.
  - `deleteAndBoardStatusChangeBothSucceedInTurn`: 기존 `concurrently`로 게시판 잠금 대기열에 세운 뒤 겹친다. 5라운드 동안 삭제 204, `PATCH /api/boards/{id}` 200, INACTIVE 반영, 글 행 0건이다.
  - `deleteAndPublishSwitchNeverActivateDeletedPost`: VERIFYING Job으로 `IndexingExecutionService.complete`와 삭제를 겹친다. 테스트 안의 helper `overlapped`가 두 작업이 모두 잠금을 기다릴 때까지 확인한다. 5라운드 동안 삭제 409, 전환 true, 글 PUBLISHED·활성, Job SUCCESS다. 어느 쪽이 먼저 잠금을 얻든 결과가 같다.
  - `deleteBeforePublishSwitchIsRejectedAsIndexingInProgress`, `deleteAfterPublishSwitchIsRejectedAsPublishedNotDeletable`: 두 실행 순서의 409 코드(`POST_INDEXING_IN_PROGRESS`, `POST_PUBLISHED_NOT_DELETABLE`)를 순서를 고정해 확인한다.
  - red: 이미 구현된 동작을 확인하는 테스트라 첫 실행부터 통과했다(PA가 5b35c9b에서 `gradlew test --tests ...PostDeleteConcurrencyTest` 실행, 종료 0). 구현을 바꿔서 red를 만들지 않았다. 기존 단언과 공유 Support는 바꾸지 않았다. 테스트 보완은 0회다.
- R-2: `ParseJobService.deleteAll`을 `@Transactional(propagation = Propagation.MANDATORY)`로 바꿨다.
- R-3: "청크을"을 "청크를"로, "출처을"을 "출처를"로 고쳤다.
- R-4: `BoardQueryRepositoryImpl.findWithLock` 위에 한글 주석 2줄을 달았다. 내용은 `for no key update`와 KEY SHARE 비충돌 전제, 그리고 잠금 모드·방언을 바꿀 때 다시 확인하라는 것이다. PA가 `SPRING_JPA_SHOW_SQL=true`로 실제 SQL `... from boards b1_0 where b1_0.board_id=? for no key update`를 확인한 뒤 달았다.
- 커밋 순서: test 커밋(5b35c9b)이 fix 커밋(c06764c)보다 앞선다. fix 커밋에는 테스트 diff가 없다. 커밋 메시지에 AI 서명은 없다.
- 보호 경로: `git diff --name-only 3503bd9 develop-post-delete-PA3`는 5파일이고 모두 `policy-chat-backend/src/` 아래다. docs, 하네스, CLAUDE.md, 빌드 설정, Flyway, `global/`, FE는 바뀌지 않았다.
- 병합: `4b52685 merge: develop-post-delete-PA3`. 충돌은 없었다.

### 통합 검증 (4b52685, 메인 작업 폴더, PL 새 실행)

| 명령 | 종료 | 결과 |
|---|---|---|
| `policy-chat-backend: ./gradlew build` | 0 | 287 tests, 0 failures, 0 errors, 4 skipped(OllamaEmbeddingLiveTest). 이전 283건에 4건이 늘었다. `PostDeleteConcurrencyTest`는 11건이다. 로그는 scratchpad `build-4b52685.log` |

- FE는 변경 파일이 없어 실행하지 않았다. 1133304의 FE 결과(118 통과, typecheck 0, build 0)가 그대로 유효하다.
- 로컬 compose 확인: API·화면 동작이 바뀌지 않았다(트랜잭션 전파 속성, 주석, 테스트만 바뀜). 그래서 다시 하지 않았다.
- 정리: PA3 worktree는 clean을 확인한 뒤 `git worktree remove`로 지웠고, prune 뒤 목록에는 메인 작업 폴더만 남았다. `develop-post-delete-PA3`와 `worktree-agent-*` 1개는 `git branch -d`로 지웠다. 원격에는 올리지 않았다.
- 자동 수정·보고 복구·환경 재실행은 모두 0회다.
- 리뷰에서 볼 부분: 새 동시성 테스트의 대기 조건(`overlapped`의 `lockWaiters() >= 2`)과 단언이 B-11과 맞는지. 그리고 `deleteAll`을 MANDATORY로 바꾼 뒤에도 호출 경로가 `PostService.delete` 트랜잭션 안에만 있는지.
