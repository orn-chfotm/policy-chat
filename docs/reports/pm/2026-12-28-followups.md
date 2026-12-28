# 남은 작업 6건 요구사항

- task: `followups` / 통합 브랜치: `develop-followups` (`develop`에서 생성)
- design: `none`
- 승인 근거(모두 2026-12-28, 메인 세션 전달)
  - B1~B4: 사용자 지시 "1번부터 쭉"
  - B2의 문서 수정: 사용자가 A안을 승인함(`docs/reports/cto/proposals/job-polling-watcher-rule/decision.json`)
  - B5·B6: 이 태스크에 넣도록 사용자가 승인함. 이미 승인된 제안 `file-delete-after-commit`, `post-delete-es-cleanup`의 남은 부분이다
- 시작 조건: [pdf-highlight](2026-12-28-pdf-highlight.md)가 리뷰를 통과한 뒤. 바꾸는 파일이 겹치지 않으므로 `develop` 병합까지 기다릴 필요는 없다. 다만 메인 작업 폴더의 브랜치가 바뀌므로, 사용자가 그 폴더에서 pdf-highlight를 검수하는 중이면 끝난 뒤 시작한다.

## 1. 무엇을, 왜

| # | 내용 | 이유 | 대상 |
|---|---|---|---|
| B1 | 삭제·발행 전환 겹침 테스트에서 409 오류 코드 확인(R2-1), 정적 import 순서 정리(R2-2) | 지금은 상태 코드만 봐서 다른 409가 나와도 통과한다 | `policy-chat-backend/src/test/java/com/easypolicy/indexing/PostDeleteConcurrencyTest.java` |
| B2 | Job 폴링 규칙 갱신(R10-2, 승인된 A안) | 색인 Job은 레이아웃의 감시기 한 곳이, 추출 Job은 글 화면이 폴링하는데 규칙 예시는 이를 구별하지 않는다 | `policy-chat-admin-frontend/.claude/rules/data/01-fetch.md` 3절 (보호 경로, CTO가 반영) |
| B3 | `.DS_Store` 무시 | macOS가 만드는 파일이 미추적 파일로 남는다 | 루트 `.gitignore` |
| B4 | `crypto.randomUUID` 없이 발행 키 생성 | `http://<서버 IP>`로 접속하면 보안 컨텍스트가 아니어서 이 함수가 없고 발행이 실패한다 | `policy-chat-admin-frontend/src/features/post/hooks/usePublishPost.ts:17` (+test) |
| B5 | 파일 저장 실패 뒤 정리도 실패하면 원래 예외를 던지고 정리 실패는 WARN으로 남김 | 지금은 정리(`delete`)의 예외가 원래 예외를 가리고 WARN도 남지 않는다 | `policy-chat-backend/src/main/java/com/easypolicy/post/service/PostFileStorage.java:34-37` (+test) |
| B6 | 지운 글의 ES 정리 테스트 2개 추가 | 승인된 제안의 효과 확인 항목 중 테스트가 없는 부분이다 | `policy-chat-backend/src/test/java/com/easypolicy/indexing/`의 테스트 |

근거: [post-delete 재리뷰](../review/2026-12-28-post-delete-r2.md) 7절, [색인 리뷰 r10](../review/2026-12-27-indexing-r10.md), [API 계약](../../project/backend/01-api-contract.md) 52·84·98행, `docs/reports/cto/proposals/<id>/proposal.json`

## 2. 수용 기준

| # | 기준 |
|---|---|
| B1-1 | `deleteAndPublishSwitchNeverActivateDeletedPost`가 삭제 응답의 409와 `$.code`를 함께 확인한다. `$.code`는 `POST_INDEXING_IN_PROGRESS`, `POST_PUBLISHED_NOT_DELETABLE` 중 하나다. 기존 단언은 줄이지 않는다 |
| B1-2 | `org.awaitility` 정적 import가 `org.assertj` 다음, `org.springframework` 앞에 있고 묶음 사이 빈 줄이 없다 |
| B2-1 | `01-fetch.md`는 3절만 바뀌고, 승인된 제안의 "변경 후 (3절 전문)"과 같다 |
| B3-1 | 루트와 하위 폴더의 `.DS_Store`가 `git check-ignore`에 걸린다. 이미 추적 중인 `.DS_Store`가 있으면 지우지 않고 보고한다 |
| B4-1 | `crypto.randomUUID`가 없는 환경에서 발행 요청이 1~100자 키로 나간다(테스트) |
| B4-2 | 응답을 받지 못해 다시 보내면 같은 키를 쓰고, 응답을 받은 뒤(성공, 오류 응답)의 새 발행은 다른 키를 쓴다(테스트) |
| B4-3 | 키는 `crypto.getRandomValues`로 만든다. `Math.random`과 새 라이브러리는 쓰지 않는다. `randomUUID`가 있을 때의 분기도 두지 않는다 |
| B5-1 | 저장과 정리가 모두 실패하면 저장의 원래 `IOException`을 원인으로 가진 `UncheckedIOException`이 나온다(테스트) |
| B5-2 | 이때 정리 실패가 WARN으로 한 번 남는다. `storage_key`만 적고 예외 종류·메시지·stack trace는 넣지 않는다. 문구와 형식은 `PostFileCleaner`에 맞춘다(테스트) |
| B5-3 | 정리가 성공하는 저장 실패, 정상 저장, `delete`의 공개 동작은 그대로다. 계약 문서는 바꾸지 않는다 |
| B6-1 | 지운 글의 ES 정리가 실패하면 `postponeCleanup`이 성공한다. 정리 기록이 남고 `due_at`이 재시도 간격만큼 뒤로 밀리며, 다음 정리 때 문서와 기록이 지워진다 |
| B6-2 | 색인에 실패한 `APPROVED` 글을 지운 뒤 정리 Worker가 ES 문서와 `index_cleanups` 기록을 모두 지운다. 정리하기 전에 문서가 1건 이상, 기록이 1건 있음을 먼저 단언한다 |
| 공통 | BE 변경 파일은 B1·B5·B6의 테스트와 `PostFileStorage.java`뿐이다. `./gradlew build`와 `npm run typecheck`, `npm test`, `npm run build`가 성공한다 |
| 마무리 | 4절의 커밋 대상이 모두 `develop-followups`에 있고, 제안 세 건이 `applied`다 |

### 고려점

- B5: `PostFileCleaner`가 `PostFileStorage`를 주입받으므로 `store`에서 `PostFileCleaner`를 쓰면 순환한다. `store` 안에서 잡아 로그를 남긴다. 제안서에는 "storage_key와 예외 종류"라고 적혀 있지만 `storage_key`만 남기는 것으로 사용자가 승인했다.
- B6-2: 색인이 최종 실패하면 바로 지울 정리 기록이 생기고 같은 Worker 실행에서 문서가 지워진다(`IndexingWorkerCleanupTest.removesPartialDocumentsOfFailedPostOnly`). 그대로 쓰면 글을 지우기 전에 문서가 이미 없어 테스트가 아무것도 확인하지 못한다. 첫 정리를 실패하게 해서 일부 문서를 남긴 뒤 글을 지운다.
- 기존 테스트 `PostDeleteApiTest.cleanupWorkerRemovesEsDocumentsOfDeletedPost`와 겹치지 않게 한다.

## 3. 범위 밖

- B5를 뺀 BE 운영 코드, API 계약, HTTPS 적용, 발행 화면의 문구·배치
- `PostDeleteConcurrencyTest`의 다른 겹침 테스트 단언 보강(R2-1이 가리킨 곳은 발행 전환 테스트다)
- 관리자 웹의 폴링 코드 변경(B2는 문서만 맞춘다)
- 남은 원본 파일을 다시 지우는 기능

## 4. 마무리와 커밋 대상

순서: PA 병합과 BE·FE 빌드·테스트 통과 → 메인 세션이 CTO 재호출 → CTO가 B2를 반영하고 세 제안을 `applied`로 보고 → hook이 `result.json` 기록 → PL이 아래 파일을 커밋하고 최종본 보고 → Reviewer.

- `policy-chat-admin-frontend/.claude/rules/data/01-fetch.md`
- `docs/reports/cto/proposals/job-polling-watcher-rule/`의 `proposal.json`, `decision.json`, `result.json`
- `docs/reports/cto/proposals/file-delete-after-commit/result.json`
- `docs/reports/cto/proposals/post-delete-es-cleanup/result.json`
- 이 기획 문서와 PL 보고서

`result.json`은 hook만 쓴다. 기록되지 않으면 직접 만들지 않고 보고 복구를 적용한다. `job-polling-watcher-rule/`은 지금 메인 작업 폴더에 있으므로 `develop-pdf-highlight`에 섞어 커밋하지 않는다. `docs/reference/document/`의 추적하지 않는 PDF도 커밋하지 않는다.

## 5. 스텝 판단

| 스텝 | 실행 | 사유 |
|---|---|---|
| Design | 스킵 | 화면 외형 변경이 없다 |
| CTO | 실행 | B2가 보호 경로 수정이고, 승인된 제안 세 건을 `applied`로 닫아야 한다. 새 기술 결정은 없다 |
| PL | 실행 | BE·FE 코드와 테스트 변경 |
| Reviewer | 실행 | 항상. 4절의 커밋까지 포함한 최종본에 호출한다 |

### 간소화 경로와 필수 리뷰 대상

- **간소화 경로는 쓰지 않는다.** B2가 보호 경로이고 작업 단위도 둘(BE, FE)이다. B6만 따로 봐도 결론은 같다.
- B6은 색인 Job의 테스트만 더하고 업무 동작을 바꾸지 않으므로 `docs/README.md`의 "아래 업무를 바꾸면"에 해당하지 않는다고 판단했다. 그래서 PL 사전 검토(`test-first: test`) 없이 진행한다. 대신 Reviewer에게 B1·B6이 결함을 실제로 잡는지 집중해 보게 한다.
- B6이 결함을 드러내면 색인 운영 코드 수정은 필수 리뷰 대상이고 승인 범위 밖이다. PA는 고치지 않고 보류하며, PL이 원인을 보고한다. B6에 의존하지 않는 작업은 계속한다.

### PA 분리 제안 (결정은 PL)

| PA | 항목 | 사유 |
|---|---|---|
| PA1 | B1, B5, B6 | 모두 작은 BE 변경이고 같은 Gradle·Testcontainers 검증을 쓴다. 나누면 전체 빌드만 두 번 한다. 항목별로 커밋을 나눈다 |
| PA2 | B3, B4 | FE와 루트 설정. PA1과 파일이 겹치지 않아 병렬로 할 수 있다 |

### 테스트 단계

지시는 두 PA 모두 `test-first: integrated`다. 항목별 증거는 다음과 같다.

| 항목 | red 증거 |
|---|---|
| B4, B5 | 보통의 red → `test: ` 커밋 → green → 구현 커밋. B5는 지금 코드에서 정리의 예외가 나와 실패해야 한다 |
| B1, B6 | 이미 있는 동작을 확인하므로 처음부터 통과하는 것이 정상이다. 억지로 red를 만들지 않고, 테스트가 결함을 잡는지를 아래 방법으로 확인해 red를 대신한다 |

- B1: 기대 코드를 잠시 다른 값으로 바꿔 실패를 확인한다.
- B6-1: `postponeCleanup`의 기록 갱신을 잠시 빼고 실패를 확인한다.
- B6-2: Worker의 ES 문서 삭제와 `finishCleanup`의 기록 삭제를 각각 잠시 빼고 실패를 확인한다.
- 잠시 바꾼 코드는 커밋하지 않고 되돌린다. 바꾼 내용, 명령, 종료 코드, 실패한 단언을 보고에 남기고, 되돌린 뒤 `git diff`가 비었는지 확인한다.

## 6. 사용자 검수 항목

- `http://<서버 IP>`로 관리자 웹을 열어 발행이 되는지 확인

## 7. 태스크 목록

| # | 태스크 | 의존 | 상태 |
|---|---|---|---|
| T-1 | CTO: B2 제안 | - | 완료(`job-polling-watcher-rule`) |
| T-2 | 사용자: B2 승인·반려 | T-1 | 완료(A안 승인) |
| T-3 | PL: 브랜치 생성, PA 지시 | pdf-highlight 리뷰 통과 | 대기 |
| T-4 | PA1: B1, B5, B6 | T-3 | 대기 |
| T-5 | PA2: B3, B4 | T-3 | 대기 |
| T-6 | PL: 병합, BE·FE 빌드·테스트, 로컬 발행 확인 | T-4, T-5 | 대기 |
| T-7 | CTO: B2 반영, 제안 세 건 `applied` 보고 | T-6 | 대기 |
| T-8 | PL: 4절의 파일 커밋, 최종본 보고 | T-7 | 대기 |
| T-9 | Reviewer | T-8 | 대기 |
| T-10 | 사용자 검수 후 `develop` 병합 | T-9 | 대기 |

## 8. 진행 기록

| 시각(KST) | 역할 | 구간 | 내용 |
|---|---|---|---|
| 2026-12-28 미측정 | PM | 기획 | B1~B4 요구사항·수용 기준 정리 |
| 2026-12-28 미측정 | PM | 기획 | B2 승인 반영, B5·B6과 마무리 조건 추가, 간소화 경로·PA 분리·테스트 단계 재판단 |
