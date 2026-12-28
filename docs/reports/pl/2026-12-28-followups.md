# 남은 작업 6건 통합 보고 (followups)

- task: `followups` / 통합 브랜치: `develop-followups` (`develop` 5985f9d에서 생성) / design: `none`
- 기준: [기획](../pm/2026-12-28-followups.md)
- 검증한 코드 커밋: `7286a16` (BE는 `c719365`와 같다)
- **상태: 새 최종본.** B1~B6은 `8139060`에서 리뷰를 통과했다. 그 뒤 `develop` 병합과 B7을 더했으므로 다시 리뷰받아야 한다. 1~8절은 `8139060` 시점의 기록이고, 달라진 내용은 9절이 대신한다.

## 1. 작업 분리와 진행

| 담당 | 범위 | 커밋 | hook 판정 |
|---|---|---|---|
| PA1 (`integrated`) | B1, B5, B6 | B5 red `cf9c806` → 구현 `c064906`, B1 `e7615b5`, B6 `c78bcdf` → 병합 `ba690f7` | ✅ 12:40:36 |
| PA2 (`integrated`) | B3, B4 | B3 `d83ffa6`, B4 red `490e8a7` → 구현 `bca6b69` → 병합 `c719365` | ✅ 12:10:58 |
| CTO | B2, 제안 3건 처리 | PL이 `d431f99`로 커밋 | ✅ 12:56:21 |

- 병합 충돌, PA 재호출, 자동 수정, 테스트 보완은 없었다.
- 테스트 커밋이 구현보다 앞서고, 그 뒤 같은 테스트 파일은 바뀌지 않았다.
- PA 브랜치에 보호 경로 변경은 없었다. 통합 브랜치의 보호 경로 변경은 CTO가 승인된 제안대로 고친 `01-fetch.md` 하나다. BE 운영 코드는 `PostFileStorage.java`만 바뀌었다.
- 두 PA의 worktree와 브랜치는 지웠다. `worktrees/agent-a88fe54a034f6dd27`은 이 작업 전부터 있던 폴더라 두었다.

## 2. 수용 기준

| # | 결과 | 근거 |
|---|---|---|
| B1-1, B1-2 | 충족 | `deleteAndPublishSwitchNeverActivateDeletedPost`가 409와 `$.code`를 확인한다. import 순서는 diff로 확인 |
| B2-1 | 충족 | 이전 파일의 3절만 승인된 "변경 후 (3절 전문)"으로 바꾼 결과가 현재 파일과 같다(줄바꿈 문자만 맞추고 스크립트로 비교) |
| B3-1 | 충족 | 루트와 두 하위 폴더에서 `git check-ignore -v`로 확인. 추적 중인 `.DS_Store` 없음 |
| B4-1, B4-2 | 충족 | `usePublishPost.test.ts` 4개 |
| B4-3 | 충족 | 코드 확인. `getRandomValues` 16바이트를 16진수 32자로 바꾼다 |
| B5-1, B5-2 | 충족 | `PostFileStorageTest.keepsStoreFailureAndWarnsWhenCleanupAlsoFails` |
| B5-3 | 충족 | `leavesNoFileAndNoWarningWhenCleanupSucceeds`, 기존 테스트 |
| B6-1 | 충족 | `PostDeleteApiTest.postponesFailedCleanupOfDeletedPostAndRemovesItLater` |
| B6-2 | 충족 | `PostDeleteApiTest.cleanupWorkerRemovesLeftoverDocumentsOfDeletedFailedPost` |
| 공통 | 충족 | 4절 |
| 마무리 | 충족 | `job-polling-watcher-rule`, `file-delete-after-commit`, `post-delete-es-cleanup`이 `applied`이고, 기획 4절의 커밋 대상이 모두 브랜치에 있다 |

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

- `c719365` 뒤에 바뀐 것은 `01-fetch.md`와 `docs/reports/`뿐이다(`git diff`로 확인). 코드가 같으므로 위 증거를 재사용했고 다시 실행하지 않았다.
- FE 테스트는 병렬 수를 4로 줄여 실행했다. 기본 병렬에서는 `PostEditor.view.test.tsx`가 5초 제한을 간헐적으로 넘는다(`develop`에도 있는 문제). 기본 `npm test`는 이번에 실행하지 않았다.
- **로컬 실행 확인은 생략했다.** 로컬 Compose를 사용자가 `develop-pdf-highlight` 검수에 쓰고 있어 다시 빌드하거나 데이터를 바꿀 수 없었다. 발행 키는 단위 테스트로만 확인했다. 기획 T-6의 로컬 발행 확인은 그 검수가 끝난 뒤 메인 세션이 한다.

## 5. 남은 순서

1. Reviewer가 최종본을 리뷰한다.
2. pdf-highlight 검수가 끝나면 메인 세션이 로컬에서 발행을 확인한다.
3. 사용자 검수 뒤 `develop`에 병합한다.

## 6. 사용자 검수 항목

- `http://<서버 IP>`로 관리자 웹을 열어 발행이 되는지 확인. `localhost`에서는 원래 되던 동작이라 이 수정이 확인되지 않는다.

## 7. 리뷰에서 볼 부분

- B1, B6 테스트가 결함을 실제로 잡는지(3절).
- B6-2에서 글을 지울 때 정리 기록이 이미 있다(첫 정리가 실패해 미뤄진 기록). 기록이 없을 때 새로 만드는 경로는 기존 `createsCleanupRecordDueNowWhenPostHadIndexingJob`이 확인한다.
- B5의 로그는 제안서의 "예외 종류"를 빼고 `storage_key`만 남긴다. 기획 고려점에 적힌 사용자 승인에 따른 것이다.
- 필수 리뷰 대상은 없다. 색인 쪽은 테스트만 더했다.

## 8. 시간 (KST, 2026-12-28)

| 구간 | 시각 |
|---|---|
| PL 브랜치 생성 / PA 호출 | 11:57 / 11:59 |
| PA2 구현·검증 | 11:59~12:10 |
| PA1 구현·검증 | 11:59~12:40 |
| PL 병합·FE 검증 / BE 빌드 | 12:41~12:43 / 12:43~12:52 |
| CTO 반영 / PL 마무리 시작 | 12:55~12:56 / 12:56 |

- 마무리 중 `guard-protected.js`가 PL 명령을 한 번 차단했다. `result.json`의 커밋과 보고서 수정을 한 명령에 넣은 것이 원인으로 보인다. 커밋만 따로 실행했고 `result.json` 내용은 고치지 않았다.

## 9. 리뷰 통과 뒤 추가 (B7, develop 병합)

- 근거: 사용자 추가 승인(2026-12-28, 메인 세션 전달). 기존 기획을 재사용했다. `8139060` 리뷰는 [통과](../review/2026-12-28-followups.md)했다.
- 리뷰의 권장 지적 R-1(`PostFileStorage.java` 주석 문구)은 메인 세션 지시에 따라 고치지 않았다.

### 9.1 변경

| 내용 | 커밋 |
|---|---|
| `develop`(`c47081a`, pdf-highlight 포함) 병합. 충돌 없음. 더해진 diff는 `5985f9d..develop`과 같다 | `40973cf` |
| B7: `vitest.config.ts`에 `testTimeout: 15_000`(PA3, `test-first: none 테스트 설정 변경`, hook ✅ 14:16:13) | `950cb26` → 병합 `7286a16` |

- B7 사유: 병렬 실행으로 CPU가 바쁠 때 `PostEditor.view.test.tsx`의 승인 테스트가 기본 5초를 간헐적으로 넘었다. 기존 설정 값, 테스트, 단언은 바꾸지 않았다. 재호출과 자동 수정은 없었고 PA3의 브랜치와 worktree는 지웠다.

### 9.2 통합 검증 (`7286a16`, 메인 작업 폴더, PL 실행, 14:16~14:19)

| 명령 | 종료 코드 | 결과 |
|---|---|---|
| `npm test` 3회 연속(병렬 옵션 없음) | 0 / 0 / 0 | 매회 22 files, 139 passed. 41.0초 / 42.9초 / 38.5초 |
| `npm run typecheck` | 0 | |
| `BE_INTERNAL_URL=http://127.0.0.1:8080 npm run build` | 0 | |
| `./gradlew build` | 재사용 | `git diff c719365 HEAD -- policy-chat-backend`가 비어 있어 4절의 증거를 쓴다 |

- PA3 worktree에서도 `950cb26`으로 `npm test`를 3회 연속 실행해 모두 종료 코드 0이었다(각 139 passed).
- CPU 부하를 일부러 걸지는 않았다. 6회 통과는 간헐적 실패가 없어졌다는 증명이 아니다. 테스트가 15초를 넘으면 다시 실패할 수 있다.

### 9.3 발행 확인 (메인 세션 실행, 전달받은 결과)

- `520b330` 코드로 별도 Compose 환경을 띄우고, 보안 컨텍스트가 아닌 HTTP 호스트 이름으로 headless Chrome에서 발행 버튼을 눌렀다. `isSecureContext`는 false, `crypto.randomUUID`는 undefined였다.
- 요청의 `Idempotency-Key`는 32자, 응답은 202였다. 색인 63/63 뒤 글이 `PUBLISHED`가 됐다.
- 실제 다른 PC에서 IP로 접속한 것은 아니다. 임시 환경은 지웠다.
- 이 결과가 4절의 "로컬 실행 확인 생략"과 5절의 2번을 대신한다. `520b330` 뒤에 `usePublishPost.ts`와 BE 코드는 바뀌지 않았다.

### 9.4 리뷰와 검수

- 리뷰에서 볼 부분: `520b330` 이후의 변경. pdf-highlight 코드는 이미 리뷰를 통과한 내용이고, 새로 더한 코드는 `vitest.config.ts` 하나다.
- 사용자 검수: 실제 다른 PC에서 `http://<서버 IP>`로 발행(6절).

### 9.5 시간 (KST)

| 구간 | 시각 |
|---|---|
| PL `develop` 병합 / PA3 | 14:08 / 14:09~14:16 |
| PL 병합·통합 검증 | 14:16~14:19 |
