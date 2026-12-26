# 색인: 발행 화면 SUCCESS 전환 알림 (사용자 검수 피드백)

- 요청(2026-12-26 브라우저 검수): 글 화면에 머무는 동안 색인이 끝나면 "발행되었습니다." 알림을 띄운다. 다른 화면으로 옮겼으면 띄우지 않는다.
- 범위: 같은 태스크·승인 범위(발행 화면), 작업 흐름 6절 간소화. FE만, `design: none`(기존 `notify`), `test-first: integrated`.

## 1. 작업 분리

| PA | 브랜치(분기점) | 범위 | hook 판정 |
|---|---|---|---|
| PA11 | `develop-indexing-PA11`(`d2dbe05`) | `features/job/hooks/useIndexingJob.ts`와 테스트 | 성공(22:16:06) |

## 2. 변경과 판단

- 진행 중을 본 Job이 SUCCESS가 되면 `router.refresh()` 뒤 `notify('발행되었습니다.')`. FAILED에는 알림을 더하지 않았다.
- `onStarted`가 이미 끝난 SUCCESS Job을 받으면(같은 키 재전송) 같은 알림을 띄운다. 사용자가 이 화면에서 누른 결과이기 때문이다.
- jobId 기준 ref로 한 Job에 한 번만 띄운다. refresh 재렌더와 onStarted 뒤 effect 경로에서도 중복이 없다.
- unmount: gcTime 0과 구독 해제로 폴링·effect는 멈춘다. 그래도 이미 보낸 재시도 요청의 응답은 `onStarted`로 들어올 수 있어 mounted ref로 막았다.
- 처음부터 SUCCESS인 initialJob은 진행 중을 본 적이 없어 알림이 없다.
- 테스트 커밋 `74e238f`(red: 6건 중 3건 실패) 다음에 구현 커밋 `e7e0762`(green)이 왔다. 이후 테스트 diff는 없다.
- `docs/project/frontend/01-admin.md`와 어긋나는지는 확인하지 않았다(PA도 판단 보류). 문서에 이 알림을 적을지는 사용자가 정한다.

## 3. 병합·검증

- 보호 경로: `d2dbe05..e7e0762` 변경 파일 2개(admin-frontend `features/job/hooks/`)에 보호 경로 없음.
- 병합 `6a8c090`, 충돌 없음. PA11 worktree, `develop-indexing-PA11`, `worktree-agent-*` 브랜치 삭제(원격에는 올리지 않음).

| 대상 | 실행 주체·커밋 | 명령 | 종료 코드 | 결과 |
|---|---|---|---|---|
| FE test | PL, `6a8c090` | `npm test` | 0 | 15 파일 76건 통과 |
| FE typecheck | PL, `6a8c090` | `npm run typecheck` | 0 | 오류 없음 |
| FE build | PL, `6a8c090` | `BE_INTERNAL_URL=http://localhost:8080 npm run build` | 0 | 성공 |
| Compose | PL, `6a8c090`, 22:16 | `docker compose up -d --build --wait policy-chat-admin-frontend` | 0 | 새 이미지로 재기동, `:3000` 응답 307(로그인 이동) |
| HTTP 발행 | PL | `POST /api/posts/2/publish` | - | `202 QUEUED`(job 12), 6초 뒤 `SUCCESS` `processed 2/2`, 게시판 1 `activePostId` 1 → 2 |

PA가 typecheck·build를 돌린 뒤 주석 한 줄을 고쳐서 PL이 통합 커밋에서 세 명령을 다시 돌렸다.

## 4. 사용자 검수

- 글 화면에서 발행한 뒤 머물면 SUCCESS 시점에 "발행되었습니다."가 한 번 뜨는지.
- 발행 직후 다른 화면으로 옮기면 알림이 뜨지 않는지.
- 이미 발행이 끝난 글을 열면 알림이 뜨지 않는지.

## 5. 시간·횟수

| 구간 | 시각(KST) |
|---|---|
| PL 시작, PA11 브랜치 생성 | 22:14 |
| PA11 실행 | 22:14:27 ~ 22:16:06 |
| 병합, 재검증, Compose, HTTP 확인, 보고 | 22:16 ~ 22:19 |

구현 자동 수정 0회, 테스트 보완 0회, 보고 복구 0회, 재호출 0회.
