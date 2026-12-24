# 공통 하네스 분리(harness-portable) 재리뷰

- 대상: `develop-harness-portable` `37547b8f1edf141854d1f8a7e6ec1d726e06dacf` (이전 리뷰 `2a43fa7` 이후 파일 4개)
- 결과: 성공. 새 지적 없음
- 이전 리뷰: `docs/reports/review/2026-12-24-harness-portable.md`

## 이전 지적 처리

| 번호 | 결과 | 확인 |
|---|---|---|
| 1 (필수) 첫 커밋 예외 | 해결 | `guard-unreviewed.js:121`. `commit`이고 저장소에 커밋이 하나도 없을 때만 허용한다. git 명령이 실패하면 허용하지 않는다. 기존 저장소에서 브랜치를 만들면서 하는 commit·cherry-pick·revert·am이 차단되고, 빈 저장소에서는 commit만 통과한다. `rebase`는 시험에 없지만 같은 조건식으로 차단된다 |
| 2 외부 worktree 보호 | 해결 | `guard-protected.js:79`. 실제 외부 worktree의 하위 폴더 cwd에서 보호 경로 4건 차단, 코드 1건 허용. 메인 폴더를 먼저 비교하므로 기존 판정은 그대로다 |
| 3 기존 worktree 이동 | 병합 직후 처리 예정 | 파일은 바꾸지 않았다. 아래 순서를 지키면 병합을 막을 이유가 없다 |
| 4 커밋 단계 | 해결 | `ai-process/README.md` 2절 5항. 새 저장소와 기존 저장소의 절차가 hook 동작과 맞는다 |
| 5 채팅 테스트 규칙 | 해결 | 채팅 스택 표에 추가됐다 |

## 병합 직후 할 일 (3번)

`indexing`을 `worktrees/indexing`으로 옮기고 `harness`를 제거한다. 끝날 때까지 `git add .`와 서브에이전트 실행을 피한다. 그동안 `.claude/worktrees/`는 무시되지 않고, 그 안의 서브에이전트 쓰기는 차단된다.

## 실행 증거

- 추가 실행: `hooktest5.js`를 이 커밋의 hook으로 다시 돌려 63건 모두 통과했다. 필수 지적의 수정을 직접 확인하기 위해서다.
- 재사용: `hooktest4.js` 결과 `r4-*.txt` 6묶음, 83개 PASS, 실패 없음.
- 수정 전 코드에서 새 시험이 실패했다는 내용은 메인 세션의 보고이며 다시 확인하지 않았다.
- 앱 코드 변경이 없어 빌드·테스트는 돌리지 않았다.
