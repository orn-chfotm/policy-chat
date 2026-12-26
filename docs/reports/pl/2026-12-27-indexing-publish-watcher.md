# 색인: 앱 공통 발행 감시기 (사용자 검수 피드백 2차)

- 요청(2026-12-26): 다른 화면으로 옮겨도 발행 결과 알림이 떠야 한다. 어떤 글인지 확실히 알 수 있는 문구로 띄운다. 실패도 알린다. 새로고침 뒤에도 이어서 확인한다(sessionStorage를 쓰고, 탭을 닫으면 끝난다).
- PA11(`6a8c090`)의 "화면을 떠나면 알림 없음" 동작을 바꾼다. 같은 태스크·발행 화면 범위로, 작업 흐름 6절 간소화 경로를 따랐다. FE만 고쳤고 `design: none`, `test-first: integrated`.

## 1. 작업 분리

| PA | 브랜치(분기점) | 범위 | hook 판정 |
|---|---|---|---|
| PA12 | `develop-indexing-PA12`(`4f5afaf`) | admin-frontend `features/job/`, `shared/api/httpStatus.ts`, `shared/lib/notify.testing.ts`, `app/layout.tsx`, `PostEditor.view.tsx`와 테스트 | 성공(12-27 00:02:34, `docs/reports/steps/pa/2026-12-27.md`) |

## 2. 변경과 판단

- 감시기(`IndexingWatcherView`)는 `layout.tsx`에 한 번 둔다. 감시 목록은 sessionStorage `policy-chat:indexing-watch`에 `{postId, jobId, boardName, title, notify}` 배열로 저장한다.
- 폴링은 감시기 한 곳에서만 한다. 글 화면의 `useIndexingJob`은 같은 키 `['indexing-job', postId]`와 같은 설정(`indexingJobQuery`)을 `enabled: false`로 쓴다. 캐시만 읽으므로 같은 Job을 두 번 폴링하지 않는다. 글 화면은 진행 중이던 Job이 끝나면 `router.refresh()`만 한다.
- 알림 중복은 감시 목록 항목이 있는지로 판정한다. 이미 알렸는지를 따로 기록하지 않는다. `takeWatch`가 항목을 목록에서 빼면서 알릴지 함께 정하므로, 두 번째 호출에서는 알림이 나가지 않는다. StrictMode, 새로고침, 늦게 온 응답에서도 같다.
- 재시도: BE `retry`는 같은 jobId를 돌려주고 attempt를 0으로 되돌린다. 그래서 jobId+attempt는 판정 키로 쓸 수 없다. 대신 재시도를 누르면 항목을 다시 등록하므로, FAILED 알림 뒤 재시도한 SUCCESS도 알린다.
- 다른 탭에서 시작돼 진행 중인 Job을 글 화면에서 열면 `notify: false`로 등록한다. 화면 갱신을 위해서만 폴링하고 알리지 않는다. 처음부터 끝난 Job은 조회도 알림도 하지 않는다.
- 발행·재시도 응답이 이미 SUCCESS/FAILED면 폴링 없이 바로 알리고 refresh한다.
- 조회 실패는 `retry: false`로 둔다. 데이터는 진행 중 상태로 남으므로 2.5초 뒤 다시 묻고, 알림은 띄우지 않는다. 404는 알리지 않고 목록에서 뺀 뒤 캐시를 null로 비운다.
- 문구:
  - SUCCESS(info): `[게시판] '제목' 글이 발행되었습니다.`
  - FAILED(error): `[게시판] '제목' 글을 발행하지 못했습니다.` `job.error` 원문은 넣지 않았다.
  - `NoticesView`는 `{message}`를 텍스트로 렌더한다. HTML을 삽입하지 않는 것을 PL이 코드에서 확인했다.
- 한계: 제목은 발행을 누를 때의 `post.title`이다. 그 뒤 이름을 바꾸면 알림에는 이전 제목이 나온다.
- TDD:
  - 테스트 커밋 `b2047ad`가 red였다(3개 파일이 import 해석에 실패). 구현 커밋 `7310873`에서 green이 됐다.
  - 구현 커밋에서 테스트를 두 가지 보완했다. 알림은 5초 뒤 사라지므로 기록 도우미 `notify.testing.ts`를 추가했고, 2500ms 경계 대기 두 곳을 2600ms로 바꿨다. 단언을 약하게 만든 보완은 없다(PL이 diff로 확인했다).
  - 기존 "화면을 떠난 뒤 알림 없음" 테스트 2건은 바뀐 요구에 맞게 교체했다. R8-1(진행 중에서 FAILED로 바뀌면 refresh하는지)과 R8-2(이름이 오해를 부르던 테스트)도 해소했다.

## 3. 병합·검증

- 보호 경로: `4f5afaf..7310873`의 변경 파일 13개가 모두 `policy-chat-admin-frontend/src/` 아래에 있다. 보호 경로, BE, user-frontend 변경은 없다. 커밋 서명도 없다.
- 병합 커밋은 `9fa1354`이고 충돌은 없었다.
- 정리: PA12 worktree를 지웠다(clean 확인, `git worktree remove`, `prune`). `develop-indexing-PA12`과 `worktree-agent-afa011f6bdd47e3f4`도 삭제했다. 원격에는 올리지 않았다.

| 대상 | 실행 주체·커밋 | 명령 | 종료 코드 | 결과 |
|---|---|---|---|---|
| FE test | PL, `9fa1354` | `npm test` | 0 | 16개 파일, 90건 통과 |
| FE typecheck | PL, `9fa1354` | `npm run typecheck` | 0 | 오류 없음 |
| FE build | PL, `9fa1354` | `BE_INTERNAL_URL=http://localhost:8080 npm run build` | 0 | 성공 |
| Compose | PL, `9fa1354`, 00:03 | `docker compose up -d --build --wait policy-chat-admin-frontend` | 0 | 세 컨테이너 Healthy, `:3000`이 307(로그인 이동) 응답 |
| HTTP 발행 | PL | `POST /api/posts/1/publish`(새 Idempotency-Key) | - | `202 QUEUED`(job 15), 6초 뒤 `SUCCESS` `processed 2/2`, 게시판 1의 `activePostId`가 2에서 1로 바뀜 |

PA의 같은 명령 결과(커밋 `7310873`)와 PL의 병합 후 재실행 결과가 같았다.

## 4. 리뷰 집중 부분 (필수 리뷰 대상은 아니며 참고용)

- `useIndexingWatcher`는 의존 배열이 없는 effect로 매 렌더마다 결과를 처리한다. `takeWatch`의 동기 판정으로 1회만 알리는지 확인할 것.
- 글 화면이 `enabled: false`일 때 `initialData`와 감시기 `useQueries`가 키를 공유하는 동작, gcTime 0과 관찰자 해제 순서를 확인할 것.
- `notify: false`로 등록된 항목은 글 화면을 떠나도 Job이 끝날 때까지 폴링된다. 의도한 동작이다.
- `shared/lib/notify.testing.ts`는 테스트 전용 도우미인데 `src`에 있다. 규칙(test/01-unit-test)상 위치가 맞는지 확인할 것.

## 5. 문서 제안 (메인 세션이 반영)

`docs/project/frontend/01-admin.md` 3절의 알림 문장("그 글 화면에 머무는 동안 … 2026-12-26 사용자 검수 요청")을 다음으로 바꾸길 제안한다.

> 이 탭에서 발행·재시도로 시작한 색인 Job은 앱 공통 감시기가 어느 화면에서든 끝까지 확인한다. 끝나면 `[게시판 이름] '글 제목' 글이 발행되었습니다.`를, 실패하면 `[게시판 이름] '글 제목' 글을 발행하지 못했습니다.`를 한 번 띄운다. 실패 원인은 알림에 넣지 않고 글 화면의 진행 상태에서 단계·오류·재시도로 보인다. 감시 목록은 sessionStorage에 두어 새로고침 뒤에도 이어 확인하고, 탭을 닫으면 끝난다. 다른 탭이나 다른 사람이 시작한 Job, 처음 열 때 이미 끝난 Job은 알리지 않는다(2026-12-26 사용자 검수 요청).

`.claude/rules/data/01-fetch.md` 3절에 "Job 폴링 주체는 레이아웃의 감시기 한 곳이고, 화면은 같은 쿼리 키를 읽기만 한다"를 넣을지 CTO 검토가 필요할 수 있다(보호 경로).

## 6. 사용자 검수 (브라우저)

- 글 화면에서 발행한 뒤 다른 화면(게시판 목록 등)으로 옮겨도 `[게시판] '제목' 글이 발행되었습니다.`가 한 번 뜨는지.
- 글 화면에 머물러도 알림이 한 번만 뜨고 화면이 발행 완료로 갱신되는지.
- 발행 중에 새로고침해도 끝나면 알림이 뜨는지. 알림이 뜬 뒤 새로고침하면 다시 뜨지 않는지.
- 실패하면 오류 알림이 뜨는지(실패 재현이 필요해 HTTP 확인은 하지 않았다).
- 이미 발행이 끝난 글을 열면 알림이 없는지.

## 7. 시간·횟수

| 구간 | 시각(KST) |
|---|---|
| PL 시작, PA12 브랜치 생성 | 12-26 23:56 |
| PA12 실행 | 23:56:50 ~ 12-27 00:02:34 |
| 병합, 재검증, Compose, HTTP 확인, 정리, 보고 | 00:02 ~ 00:06 |

- 구현 자동 수정 0회, 테스트 보완 1회(PA 구현 커밋 안에서), 보고 복구 0회, 재호출 0회.
- 대기 중 PL Stop hook이 결과 블록이 없다고 보완을 요구했다. PA를 기다리는 동안 응답을 끝냈기 때문이다. 코드·검증에는 영향이 없다.
