# 남은 작업 6건 통합 보고 (followups)

- task: `followups` / 통합 브랜치: `develop-followups` (`develop` 5985f9d에서 생성) / design: `none`
- 기준: [기획](../pm/2026-12-28-followups.md)
- 검증한 코드 커밋: `c719365`
- **상태: 중간 보고.** B1, B3~B6은 끝났다. B2는 CTO 반영을 기다린다. 최종본이 아니므로 아직 리뷰 대상이 아니다.

## 1. 작업 분리와 진행

| PA (`integrated`) | 범위 | 커밋 | hook 판정 |
|---|---|---|---|
| PA1 | B1, B5, B6 | B5 red `cf9c806` → 구현 `c064906`, B1 `e7615b5`, B6 `c78bcdf` → 병합 `ba690f7` | ✅ 12:40:36 |
| PA2 | B3, B4 | B3 `d83ffa6`, B4 red `490e8a7` → 구현 `bca6b69` → 병합 `c719365` | ✅ 12:10:58 |

- 병합 충돌, 재호출, 자동 수정, 테스트 보완은 없었다.
- 테스트 커밋이 구현보다 앞서고, 그 뒤 같은 테스트 파일은 바뀌지 않았다.
- `git diff --name-only develop HEAD`에 보호 경로는 없다. BE 운영 코드는 `PostFileStorage.java`만 바뀌었다.
- 두 PA의 worktree와 브랜치는 지웠다. `worktrees/agent-a88fe54a034f6dd27`은 이 작업 전부터 있던 폴더라 두었다.

## 2. 수용 기준

| # | 결과 | 근거 |
|---|---|---|
| B1-1, B1-2 | 충족 | `deleteAndPublishSwitchNeverActivateDeletedPost`가 409와 `$.code`를 확인한다. import 순서는 diff로 확인 |
| B2-1 | **대기** | CTO가 반영한다 |
| B3-1 | 충족 | 루트와 두 하위 폴더에서 `git check-ignore -v`로 확인. 추적 중인 `.DS_Store` 없음 |
| B4-1, B4-2 | 충족 | `usePublishPost.test.ts` 4개 |
| B4-3 | 충족 | 코드 확인. `getRandomValues` 16바이트를 16진수 32자로 바꾼다 |
| B5-1, B5-2 | 충족 | `PostFileStorageTest.keepsStoreFailureAndWarnsWhenCleanupAlsoFails` |
| B5-3 | 충족 | `leavesNoFileAndNoWarningWhenCleanupSucceeds`, 기존 테스트 |
| B6-1 | 충족 | `PostDeleteApiTest.postponesFailedCleanupOfDeletedPostAndRemovesItLater` |
| B6-2 | 충족 | `PostDeleteApiTest.cleanupWorkerRemovesLeftoverDocumentsOfDeletedFailedPost` |
| 공통 | 충족 | 4절 |
| 마무리 | **대기** | CTO 반영과 `result.json` 3개 커밋이 남았다 |

## 3. 테스트가 결함을 잡는지 (PA1·PA2 실행)

| 항목 | 방법 | 실패한 단언(기대 / 실제) |
|---|---|---|
| B4 | 구현 전 실행 | 4개 모두 실패. 발행 요청 호출 0회 |
| B5 | 구현 전 실행 | 2개 중 1개 실패. 저장 예외 대신 정리 예외가 나옴 |
| B1 | 기대 코드를 다른 값으로 바꿈 | 바꾼 두 값 중 하나 / `POST_INDEXING_IN_PROGRESS` |
| B6-1 | `postponeCleanup`의 기록 갱신을 뺌 | 240~301초 / -1.06초 |
| B6-2 | Worker의 ES 문서 삭제를 뺌 | 문서 없음 / 4건 |
| B6-2 | `finishCleanup`의 기록 삭제를 뺌 | 기록 0 / 1 |

모두 종료 코드 1이었다. 잠시 바꾼 코드는 되돌렸고 커밋하지 않았다. B6에서 구현 결함은 나오지 않았다.

## 4. 통합 검증 (`c719365`, 메인 작업 폴더, PL 실행)

| 명령 | 종료 코드 | 결과 |
|---|---|---|
| `npm run typecheck` | 0 | |
| `npm test -- --maxWorkers=4` | 0 | 122 passed |
| `BE_INTERNAL_URL=http://127.0.0.1:8080 npm run build` | 0 | |
| `./gradlew build` | 0 | 테스트 291개, 실패 0, 건너뜀 4(실제 Ollama를 쓰는 테스트) |

- FE 테스트는 병렬 수를 4로 줄여 실행했다. 기본 병렬에서는 `PostEditor.view.test.tsx`가 5초 제한을 간헐적으로 넘는다(`develop`에도 있는 문제). 기본 `npm test`는 이번에 실행하지 않았다.
- **로컬 실행 확인은 생략했다.** 로컬 Compose를 사용자가 `develop-pdf-highlight` 검수에 쓰고 있어 다시 빌드하거나 데이터를 바꿀 수 없었다. 그래서 기획 T-6의 "로컬 발행 확인"은 하지 않았다. 발행 키는 단위 테스트로만 확인했다.

## 5. 남은 순서

1. CTO가 B2를 반영하고 `job-polling-watcher-rule`, `file-delete-after-commit`, `post-delete-es-cleanup`을 `applied`로 보고한다.
2. PL이 `01-fetch.md`와 `result.json` 3개를 커밋하고 최종본을 보고한다.
3. Reviewer → 사용자 검수 → `develop` 병합.

## 6. 사용자 검수 항목

- `http://<서버 IP>`로 관리자 웹을 열어 발행이 되는지 확인. `localhost`에서는 원래 되던 동작이라 이 수정이 확인되지 않는다.

## 7. 리뷰에서 볼 부분

- B1, B6 테스트가 결함을 실제로 잡는지(3절).
- B6-2에서 글을 지울 때 정리 기록이 이미 있다(첫 정리가 실패해 미뤄진 기록). 기록이 없을 때 새로 만드는 경로는 기존 `createsCleanupRecordDueNowWhenPostHadIndexingJob`이 확인한다.
- 필수 리뷰 대상은 없다. 색인 쪽은 테스트만 더했다.

## 8. 시간 (KST, 2026-12-28)

| 구간 | 시각 |
|---|---|
| PL 브랜치 생성 / PA 호출 | 11:57 / 11:59 |
| PA2 구현·검증 | 11:59~12:10 |
| PA1 구현·검증 | 11:59~12:40 |
| PL 병합·FE 검증 / BE 빌드 | 12:41~12:43 / 12:43~12:52 |
