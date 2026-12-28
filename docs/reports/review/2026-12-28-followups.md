# 리뷰: 남은 작업 6건 (followups)

- 대상: `develop-followups` `8139060a54332c34c211da8e8d4fb91a58e8575a`. 기준 `develop` `5985f9d`
- 기획: [pm](../pm/2026-12-28-followups.md), 통합 보고: [pl](../pl/2026-12-28-followups.md), design: `none`
- 판정: **통과**. 필수 지적은 없고 권장 지적이 1건이다.
- 남은 확인: `http://<서버 IP>`에서 실제로 발행되는지는 아직 아무도 확인하지 않았다(로컬 확인은 메인 세션, 서버 확인은 사용자).

## 1. 최종본 확인

- 시작할 때와 끝낼 때 모두 `git rev-parse develop-followups`가 지시서의 커밋과 같았다.
- `git status --porcelain`에는 지적 대상이 아닌 사용자 PDF만 있다. 코드 변경은 없다.

## 2. 검증 증거 (재사용)

- `git diff --name-only c719365 develop-followups`는 `result.json` 3개, PL 보고서, `01-fetch.md`다. 코드와 `.gitignore`는 같다. 그래서 `c719365`의 증거를 재사용했고, 이번 리뷰에서 빌드나 테스트를 새로 실행하지 않았다.
- BE: `policy-chat-backend/build/test-results/test/*.xml`을 직접 합산했다. 291개, 실패 0, 오류 0, 건너뜀 4로 PL 보고와 같다. 추가하거나 바꾼 테스트가 모두 통과 목록에 있다.
- FE: typecheck, 테스트 122개, 빌드의 결과는 PL 보고와 단계 기록으로만 확인했다. 원본 로그는 보지 못했다.
- 결함을 넣어 실패를 확인한 결과(PL 보고 3절)도 PA의 보고다. 직접 재현하지 않았고, 아래에서 코드를 읽어 같은 결론이 나오는지 확인했다.

## 3. 항목별 확인

### B1 — 충족

- 삭제 응답에 409와 `oneOf("POST_INDEXING_IN_PROGRESS", "POST_PUBLISHED_NOT_DELETABLE")`를 함께 단언한다. 다른 409가 나오면 실패한다. 기존 단언은 줄지 않았다(R2-1 해결).
- 정적 import는 `assertj`, `awaitility`, `hamcrest`, `springframework` 순서이고 사이에 빈 줄이 없다(R2-2 해결).
- 참고: 이번 실행 로그에서 겹침 테스트의 5회는 모두 `POST_INDEXING_IN_PROGRESS`로 보인다. 전환이 먼저인 순서는 `deleteAfterPublishSwitchIsRejectedAsPublishedNotDeletable`이 순서를 고정해 확인하므로 빈틈은 아니다.

### B2 — 충족

- `git diff -U0`의 변경은 모두 3절 안(44행 이후)에 있다. 3절 전문을 승인된 제안의 "변경 후 (3절 전문)"과 나란히 놓고 대조했으며 같다.
- 코드와도 맞다.
  - 감시기: `layout.tsx:24`에 한 번 있고 `useIndexingWatcher`가 `useQueries`로 폴링한다.
  - 글 화면: `useIndexingJob`이 같은 키를 `enabled: false`로 읽는다.
  - 추출: `useParseJobs`를 `PostEditor.view.tsx`만 호출한다.
  - 상태값과 `processed`·`total`: `job.types.ts`와 같다.

### B3 — 충족

- 루트, `docs/`, `docs/project/ai/`, BE·FE 하위 폴더 등 6곳이 모두 `.gitignore:14`에 걸린다. 추적 중인 `.DS_Store`는 없다.

### B4 — 충족

- 키는 `crypto.getRandomValues` 16바이트의 16진수 32자다. BE의 `@NotBlank @Size(max = 100)`을 만족한다. 무작위 128비트라 `randomUUID`(122비트)보다 충돌 가능성이 낮고, 키는 글 단위로 조회하므로 충분하다.
- 응답을 받지 못한 오류에서는 키를 유지하고, 성공이나 오류 응답 뒤에는 비운다. `frontend/01-admin.md` 54행과 같다.
- 테스트는 전역 `crypto`를 `getRandomValues`만 있는 객체로 바꾼다. `randomUUID`를 부르면 실패하므로 해당 환경을 흉내 낸다. 재전송, 성공 뒤, 409 뒤를 모두 확인한다.
- 관리자 웹 `src`에 `randomUUID` 호출은 남아 있지 않다.

### B5 — 충족

- 정리의 `RuntimeException`을 잡아 WARN을 남기고, 저장의 `IOException`을 원인으로 가진 `UncheckedIOException`을 던진다.
- WARN 문구는 `PostFileCleaner`와 같고 `storageKey`만 있다. 테스트가 원인 객체의 동일성, WARN 1건, 메시지 전체, 예외가 붙지 않았음을 확인한다.
- 정상 저장과 `delete`의 공개 동작은 그대로다. "예외 종류"를 뺀 것은 사용자 승인에 따른 것이라 지적하지 않는다.

### B6 — 충족

- `postponesFailedCleanupOfDeletedPostAndRemovesItLater`: 정리 직전에 `due_at`을 1초 전으로 당긴다. `postponeCleanup`이 갱신하지 않으면 남은 시간이 약 -1초라 240~301초 단언이 실패한다. 이어서 문서 2건이 남아 있음을 확인하고, 다시 정리해 문서와 기록이 없어지는지 본다.
- `cleanupWorkerRemovesLeftoverDocumentsOfDeletedFailedPost`: 청크 6개, 묶음 크기 4라 첫 묶음의 4건이 실제 ES에 들어간 뒤 색인이 실패한다. 직후의 정리도 실패시키므로 문서가 남는다. 글을 **지운 뒤**, 정리하기 전에 문서가 있고 기록이 1건임을 단언하므로 빈 상태에서 통과하지 않는다.
- `documentIds`는 spy를 거치지 않고 ES를 refresh한 뒤 직접 조회한다. ES 삭제나 기록 삭제를 빼면 마지막 단언이 각각 실패한다.
- 색인 운영 코드는 바뀌지 않았다.

## 4. 보안·규칙

- 보안: 새 로그에 본문, 원본 파일 이름, 경로, 예외 메시지가 없다. 키 생성에 `Math.random`을 쓰지 않는다. 비밀값 추가는 없다.
- 규칙: 주석은 한글, 식별자는 영어다. 새 의존성은 없다. BE 운영 코드 변경은 `PostFileStorage.java`뿐이다. 보호 경로 변경은 승인된 `01-fetch.md`뿐이다.
- 테스트 커밋이 구현 커밋보다 앞선다(B4 `490e8a7` → `bca6b69`, B5 `cf9c806` → `c064906`). 커밋 본문에 AI 서명은 없다.

## 5. 지적

| ID | 심각도 | 위치 | 내용 | 수정점 |
|---|---|---|---|---|
| R-1 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/post/service/PostFileStorage.java:39` | 주석 "PostFileCleaner는 이 클래스를 주입받아 쓸 수 없다"는 `PostFileCleaner`가 이 클래스를 주입받을 수 없다는 뜻으로도 읽힌다. 실제로는 주입받고 있고, 그래서 여기서 쓰면 순환한다 | "PostFileCleaner가 이 클래스를 주입받으므로 여기서 쓰면 순환한다"처럼 고친다. 동작에는 영향이 없어 병합을 막지 않는다 |

필수 지적은 없다.
