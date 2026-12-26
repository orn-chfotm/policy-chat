# 수정·삭제 대상 없음 응답(D-31)과 R5-2 통합 보고

- 근거: 사용자가 2026-12-26에 결정해 이번 태스크 범위에 넣으라고 지시했다. 규칙은 `6648b85`의 Repository 규칙(핵심 규칙 10, 6절), 예외 규칙(3절), D-31을 따랐다. 같은 태스크·승인 범위라 기획을 재사용했다.
- 통합 브랜치는 `develop-indexing`이다. 시작 `6648b85`, 병합 `dc05386`(PA9), `00c06a3`(PA10). 보고 커밋은 이 문서다. push, `develop`·`main` 병합, `0df4838` 병합은 하지 않았다.

## 1. 대상 엔드포인트 판단

| 엔드포인트 | 판단 | 근거 |
|---|---|---|
| `PATCH /api/boards/{id}` | 대상 | 상태 수정 |
| `PATCH /api/posts/{id}` | 대상 | 제목 수정 |
| `PUT /api/posts/{id}/chunks` | 대상 | 청크 트리 수정. 대상은 게시글이라 `POST_UPDATE_FAILED`를 쓴다 |
| `DELETE /api/posts/{postId}/files/{fileId}` | 대상 | 삭제. 글 없음과 파일 없음을 모두 `POST_FILE_DELETE_FAILED`로 응답한다(대상 파일이 없다는 점은 같다) |
| `POST /api/boards`, `POST /api/boards/{id}/posts`, `POST /api/posts/{id}/files` | 제외 | 생성이다. 상위 리소스가 없으면 기존 `*_NOT_FOUND`를 쓴다 |
| `POST /api/posts/{id}/copy`, `/approve`, `/publish`, `POST /api/jobs/{id}/retry`, `POST /api/posts/{postId}/parse-jobs/{jobId}/retry` | 제외 | 상태 전이 액션이다(지시대로). 애매한 점: 승인은 "내용 동결"이라 수정 성격도 있다. 사용자가 원하면 다음 범위에서 결정한다 |

- 대상 경로에는 영향 행 수를 반환하는 벌크 update·delete가 없다(dirty checking, `saveAndFlush`, `delete(entity)`). 0건 검사는 추가하지 않았다. 파일 삭제는 게시글을 잠근 뒤 파일을 조회하므로, 동시에 삭제하면 늦은 쪽이 조회 결과 없음으로 `POST_FILE_DELETE_FAILED`를 받는다.
- 청크 저장 요청에 다른 사용자가 지운 청크 id가 들어 있으면 기존 400 `CHUNK_NOT_IN_POST`가 나온다. 다만 `updatedAt` 검사(409 `POST_EDIT_CONFLICT`)가 먼저 걸리므로 바꾸지 않았다.

## 2. 계약 문서 반영용 표 (메인 세션 → `docs/project/backend/01-api-contract.md`)

| 엔드포인트 | 상태 | 이전 코드 | 새 코드 | message |
|---|---|---|---|---|
| `PATCH /api/boards/{id}` | 404 | `BOARD_NOT_FOUND` | `BOARD_UPDATE_FAILED` | 수정할 게시판이 없습니다. 이미 삭제되었을 수 있습니다. |
| `PATCH /api/posts/{id}` | 404 | `POST_NOT_FOUND` | `POST_UPDATE_FAILED` | 수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다. |
| `PUT /api/posts/{id}/chunks` | 404 | `POST_NOT_FOUND` | `POST_UPDATE_FAILED` | 수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다. |
| `DELETE /api/posts/{postId}/files/{fileId}` (글 없음) | 404 | `POST_NOT_FOUND` | `POST_FILE_DELETE_FAILED` | 이미 삭제된 파일입니다. |
| `DELETE /api/posts/{postId}/files/{fileId}` (파일 없음) | 404 | `POST_FILE_NOT_FOUND` | `POST_FILE_DELETE_FAILED` | 이미 삭제된 파일입니다. |

- 409 코드(`POST_NOT_DRAFT`, `POST_EDIT_CONFLICT`, `POST_PARSING_IN_PROGRESS`, `POST_FILE_IN_USE`)와 400 코드는 그대로다.
- 문서와 어긋나는 점: 계약 문서의 "구현한 API의 계약"에는 엔드포인트별 오류 목록이 없고 Swagger를 보라고 적혀 있다. 그런데 Repository 규칙 6절은 "API 계약의 해당 엔드포인트 오류 목록"에 새 코드를 적으라고 한다. 표를 새로 둘지 메인 세션이 결정해야 한다.

## 3. 작업과 결과

| 단위 | 브랜치·커밋 | test-first | hook 판정 |
|---|---|---|---|
| PA9: BE 예외 코드 교체, Swagger·Javadoc, R5-2 주석 | `develop-indexing-PA9`, `363e684`(`test:`, red) → `f41dffa`(`fix:`) → `a5d78ae`(`test:`, 주석만) | integrated | PA ✅ 성공(20:15:24) |
| PA10: FE 오류 알림 회귀 테스트 | `develop-indexing-PA10`, `543e09e`(`test:`) | integrated(red 없음, 아래 설명) | PA ✅ 성공(20:13:22) |

- 작업 분리: FE는 오류 code 문자열로 분기하지 않는다(`*_NOT_FOUND` 분기 0건). 그래서 BE 코드명에 의존하지 않는다고 보고 두 PA를 병렬로 실행했다.
- BE: 공유 헬퍼(`findWithLock`, `lock`, `lockDraft`)에 실패 코드를 인자로 받는 private 오버로드를 두었다. 대상 경로에서만 새 코드를 던지고, 다른 경로(`lock`·`activate`, `copy`·`approve`, `appendDraft`, 업로드 `register`, `getStored`·`markParsed`)는 기존 코드를 쓴다. 파일 삭제용으로 `PostFileService.lockDraftForRemove`를 추가했다.
- FE: 제품 코드는 바꾸지 않았다. 네 흐름 모두 이미 `handleRequestError` → `notify(message, 'error')`로 BE message를 알림으로 보여준다. 규칙상 `window.alert`는 쓰지 않으며, "alert"는 이 알림을 뜻한다. 테스트는 4건이다: `useBoardStatus.test.ts`, `usePostFiles.test.ts`, `PostTitle.view.test.tsx`는 새로 만들었고, `ChunkEditor.view.test.tsx`에는 저장 실패 시 편집 내용이 유지되는지 확인하는 테스트를 더했다.
- R5-2: `IndexCleanupConcurrentDeleteTest`의 클래스 주석과 28행 주석만 고쳤다. 새 주석은 "한 트랜잭션에서 같은 커넥션의 JDBC로 결정적으로 재현하며, 실제 두 트랜잭션의 경합은 검증하지 않는다"이다. 테스트 코드는 바꾸지 않았다.
- 구현 자동 수정, 테스트 보완, 보고 복구, 재호출은 모두 0회다.

### TDD 검토(PL)

| 항목 | PA9 | PA10 |
|---|---|---|
| ① 실행 결과·실패 원인 | red: 20:12, 4개 API 테스트 31건 중 4건이 단언 실패(종료 코드 1). 실패한 테스트는 `BoardApiTest.changesStatusOnly`, `PostApiTest.renamesDraftAndRejectsStaleOrFrozenPost`, `ChunkApiTest.validatesInput`, `ParsingApiTest.removesFileOnlyWhenNothingUsesIt`. 골격에 enum만 있어 컴파일 오류는 아니다 | red 없음. 기존 동작을 확인하는 테스트다. 검증력은 `handleRequestError`의 notify를 일시적으로 빼서 확인했다. 새 테스트 4건이 실패했고, 변형은 원복해 커밋하지 않았다 |
| ② 테스트 커밋 구성 | 테스트와 enum 골격 | 테스트 파일만 |
| ③ 수용 기준 대응 | 엔드포인트 4개, 파일 삭제는 두 경우. GET 404는 `POST_NOT_FOUND`로 유지되는지도 단언한다 | 흐름 4개 |
| ④ 필수 대상 | API 404 | 로직 훅, 폼 훅, 편집기 훅 |
| ⑤ 응답 형식 | status, code, message를 리터럴로 단언 | 404 FailResponse(AxiosError 형태) |
| ⑥ 기대값 | message 리터럴. enum에서 계산하지 않음 | `noticeStore`에 error 알림이 정확히 1건인지 단언 |

- 테스트 diff: `git diff 363e684 f41dffa -- policy-chat-backend/src/test`가 비어 있다. `a5d78ae`은 주석 diff만 있다(위에서 확인).

## 4. 병합 전 확인

- 보호 경로: 두 PA 브랜치 모두 `docs/`, `.claude/`, `CLAUDE.md`, `harness.config.json`에 변경이 없다. PA9는 `policy-chat-backend/src/{main,test}`의 16개 파일, PA10은 `policy-chat-admin-frontend/src`의 테스트 4개 파일만 바꿨다.
- 병합 `dc05386`, `00c06a3`은 충돌 없이 끝났다.
- 정리: 두 PA의 worktree, `develop-indexing-PA9`, `develop-indexing-PA10`, `worktree-agent-*` 브랜치 2개를 지웠다. 원격에는 올리지 않았다.

## 5. 검증

| 대상 | 실행 주체·커밋 | 명령 | 종료 코드 | 결과 |
|---|---|---|---|---|
| BE 전체 build | PL, `00c06a3`, 20:15~20:17 | `./policy-chat-backend/gradlew -p policy-chat-backend build` | 0 | 252건 중 실패 0, 오류 0, 건너뜀 4. 새로 실행한 이유: PA9의 마지막 커밋 `a5d78ae`에는 전체 build가 없었다 |
| FE 테스트 | PL, `00c06a3` | `npm test` (policy-chat-admin-frontend) | 0 | 14개 파일, 70건 통과 |
| FE typecheck | PL, `00c06a3` | `npm run typecheck` | 0 | - |
| FE build | PL, `00c06a3` | `BE_INTERNAL_URL=http://localhost:8080 npm run build` | 0 | - |
| Compose 재기동 | PL, `00c06a3`, 20:17 | `docker compose up -d --build --wait` | 0 | backend·admin-frontend를 새로 빌드했다. `/actuator/health` 200 |

- 테스트 건수: 이전 보고(PA8)에는 253건으로 적혀 있다. 이번 변경에서 추가되거나 삭제된 `@Test`는 0개다. 그래서 차이는 이번 변경 때문이 아니라 집계 방식의 차이로 본다. 원인은 확인하지 않았다.

### 로컬 HTTP 확인

| 요청 | 결과 |
|---|---|
| `PATCH /api/boards/999999` | 404 `BOARD_UPDATE_FAILED` "수정할 게시판이 없습니다. 이미 삭제되었을 수 있습니다." |
| `PATCH /api/posts/999999` | 404 `POST_UPDATE_FAILED` "수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다." |
| `PUT /api/posts/999999/chunks` | 404 `POST_UPDATE_FAILED` (message 같음) |
| `DELETE /api/posts/999999/files/1` | 404 `POST_FILE_DELETE_FAILED` "이미 삭제된 파일입니다." |
| `DELETE /api/posts/6/files/999999` (새로 만든 DRAFT 글 6) | 404 `POST_FILE_DELETE_FAILED` "이미 삭제된 파일입니다." |
| `GET /api/posts/999999` (유지 확인) | 404 `POST_NOT_FOUND` |
| `POST /api/boards/999999/posts` (유지 확인) | 404 `BOARD_NOT_FOUND` |
| backend 로그(최근 2분) | ERROR 0건 |

- 확인용으로 게시판 1에 DRAFT 글 6("PL확인-D31")을 만들었다.

### 사용자 검수 항목(브라우저)

- 다른 탭에서 대상이 사라진 상태에서 다음 동작을 하면 화면 위쪽 오류 알림에 위 message가 뜨는지 확인한다: 게시판 사용 여부 전환, 제목 저장, 청크 저장, 파일 삭제.
- 청크 저장이 실패해도 편집 내용이 남는지 확인한다.

## 6. 리뷰에서 볼 부분

필수 리뷰 대상은 바꾸지 않았다. 다만 아래를 봐 주면 좋겠다.

- 공유 헬퍼 오버로드 때문에 대상 밖 경로의 오류 코드가 바뀌지 않았는지.
- 파일 삭제에서 글 없음까지 `POST_FILE_DELETE_FAILED`로 묶은 판단(1절).

## 7. 시간

| 구간 | 시각(KST) |
|---|---|
| PL 시작, 코드 확인, 지시서 작성 | 20:09 ~ 20:11 |
| PA9 실행 | 20:11:22 ~ 20:15:24 |
| PA10 실행 | 20:11 ~ 20:13:22(시작 시각은 미측정) |
| 검토·병합 | 20:15 |
| 통합 검증(BE build, FE) | 20:15:43 ~ 20:17:30 |
| Compose 재기동, HTTP 확인, 정리, 보고 | 20:17:44 ~ 20:20 |
