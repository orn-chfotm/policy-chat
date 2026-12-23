# CTO 변경 제안과 승인

> 구현: `.claude/hooks/lib/proposals.js`(보호 경로·승인 판정), `.claude/hooks/guard-protected.js`(수정 차단), `.claude/hooks/steps/cto.js`(제안 확인·처리 결과 기록)

## 1. 원칙

- 보호 경로([01-roles.md](01-roles.md)의 쓰기 권한)는 `.claude/`의 hook·설정까지 모두 **사용자가 결정한다.**
- 역할 중에서는 CTO만 수정하며, 승인된 제안의 대상 파일만 수정한다. 사용자가 CTO에게 직접 요청한 수정도 제안과 승인을 거친다.
- 다른 역할은 의견을 낼 수 있지만 승인할 수 없다.
- 사용자가 메인 세션에 직접 지시한 수정은 메인 세션이 할 수 있다. 지시 없이는 수정하지 않는다.
- 모든 역할이 쓰는 `docs/reports/`, `docs/artifacts/`의 보고서·산출물은 승인 대상이 아니다. 단, 아래 제안 파일에는 이 문서의 규칙을 적용한다.

## 2. 절차

1. CTO가 `proposal.json`을 작성하고, 대상 파일은 수정하지 않은 채 작업을 마친다.
2. 메인 세션이 승인 요청을 사용자에게 보여준다.
3. 사용자가 제안별로 승인, 반려, 수정 요청을 알려준다.
4. **메인 세션**이 `decision.json`을 기록한다. 사용자의 답 없이 만들지 않는다.
5. 메인 세션이 CTO를 다시 호출한다.

| 결정 (`decision`) | CTO의 처리 | `result.json` (hook 기록) |
|---|---|---|
| 승인 `approved` | 승인된 파일을 수정하고 `applied`로 보고 | `applied` |
| 반려 `rejected` | 수정하지 않는다 | `resolved` |
| 수정 요청 `revise` | 수정하지 않고 `<id>-r2` 제안을 새로 만든다 | 기존 제안은 `resolved` |

- `resolved`는 cto 단계가 정상적으로 끝날 때 hook이 기록한다.
- 같은 보고가 다시 검사될 수 있다. hook은 `applied`를 기록할 때 보고의 식별값(agent id, `task`, `applied`, `files`)을 남기고, 모두 같은 보고만 다시 인정한다.
- 승인은 `applied`가 기록될 때까지 유효하다. 일부만 적용했거나 실패하면 열린 상태로 남는다. 다시 적용할 때 CTO는 대상 파일의 `git diff`로 이미 반영된 부분을 확인하고 남은 부분만 적용한다. 승인 뒤 다른 변경으로 대상 문장이 달라져 승인한 내용을 그대로 적용할 수 없으면 수정하지 않고 `<id>-r2`를 만든다.
- 사용자가 승인을 취소하면 메인 세션이 `decision.json`을 `rejected`로 바꾸고 `note`에 취소 사유를 쓴다. 이미 수정된 대상 파일은 `git diff`로 사용자에게 보여주고, 되돌릴지는 사용자가 정한다(되돌리기는 메인 세션이 한다).
- 반려된 제안은 새 근거가 없으면 다시 올리지 않는다. 사유는 `decision.json`의 `note`에 남긴다.
- hook 코드(`.claude/hooks/`의 파일)를 바꾸는 제안은 `change`에 확인할 사례를 적는다. 바뀐 동작마다 통과 1건과 차단(또는 보완 요구) 1건 이상이다. 경로 처리를 바꾸면 Windows 경로(`\`)와 worktree 경로(`.claude/worktrees/<name>/`) 사례를 넣는다. 적용한 뒤 CTO는 사례마다 입력 JSON을 Write로 임시 폴더에 만들고 `node <hook 파일> < <입력 파일>`로 실행한다. step hook은 기록 파일을 쓰므로 `CLAUDE_PROJECT_DIR`을 임시 폴더로 지정한다(이때 git 브랜치·커밋 검사는 확인할 수 없으므로 그렇게 적는다). 명령, 종료 코드, 출력을 `docs` evidence에 쓴다.
- 그 밖의 설정을 바꾸는 제안은 `change`에 효과를 확인할 방법을 적는다. 적용한 뒤 확인한 방법과 결과를 `docs` evidence에 쓴다. `.claude/settings.json`의 hook 등록(이벤트, `matcher`, `command`)을 바꾸면, 새 세션에서 그 이벤트와 `matcher`에 맞는 동작을 한 번 일으켜 hook의 효과(차단 메시지, `docs/reports/steps/<role>/` 기록 등)가 나타나는지 확인한다. 등록을 지운 경우는 효과가 나타나지 않는지 확인한다. 다른 설정(예: `worktree.baseRef`)은 그 설정이 바꾸는 동작을 한 번 실행해 확인한다.
- 위 확인을 하지 못했거나 결과가 기대와 다르면 `applied`로 보고하지 않는다. 파일 적용을 마치고 확인만 남았으면 `verifying`에 제안 id를, `files`에 대상 파일을 모두 적어 보고한다. 승인은 열린 상태로 남고, 확인 결과를 받은 뒤 `applied`로 다시 보고한다.
- 메인 세션이 사용자 지시로 hook·설정을 직접 고칠 때도 같은 확인을 하고 결과를 사용자에게 보여준다.

## 3. 제안하는 시점

| 시점 | 대상 |
|---|---|
| 작업 중 | 문서의 누락·충돌, 결정이 필요한 기술 사항 |
| 작업 종료 전 | 하네스(hook, 역할 지침, 작업 절차)와 프로젝트 구조의 보강점 점검 |
| 사용자 요청 ("CTO 하네스 점검" 등) | 요청한 범위 점검 |

근거가 있는 것만 제안한다. 없으면 점검한 범위를 보고한다.

## 4. 파일

`docs/reports/cto/proposals/<id>/`에 두고 git에 포함한다. `<id>`는 영문 kebab-case이며 결정 하나당 하나를 만든다.

| 파일 | 작성 |
|---|---|
| `proposal.json` | CTO. 결정이 기록된 뒤에는 수정할 수 없다 |
| `decision.json` | 사용자의 답을 받은 메인 세션만 |
| `result.json` | cto 단계 hook만 |

✅ 올바른 예
```json
{
  "type": "doc",
  "title": "게시글 API 계약 확정",
  "reason": "FE·BE 병렬 작업 전에 확정할 게시글 API의 필드와 오류 코드가 계약 문서에 없다",
  "evidence": "docs/ai-process/02-workflow.md 3절은 착수 전 작성을 요구한다",
  "change": "게시글 API의 요청·응답·오류·권한·페이징을 계약 문서에 추가한다",
  "files": ["docs/project/backend/01-api-contract.md"],
  "recommendation": "게시글 기능 착수 전에 추가",
  "alternatives": "OpenAPI 자동 생성만 사용: 문서 관리는 줄지만 구현 전에 합의할 수 없다",
  "ifRejected": "FE와 BE를 병렬로 진행할 수 없다",
  "blocking": true
}
```

❌ 금지 예
```json
{ "type": "doc", "title": "문서 정리", "files": ["docs/project/*.md"] }
```
이유와 판단 자료가 없고, 와일드카드로는 승인 범위를 정할 수 없다.

| 필드 | 내용 |
|---|---|
| `type` | `doc`(문서), `tech`(기술 채택), `harness`(하네스), `structure`(프로젝트 구조) |
| `reason`, `change`, `alternatives` | 사용자가 이 파일만 읽고 판단할 수 있게 풀어 쓴다([01-roles.md](01-roles.md) 소통 규칙). 다른 제안은 id만 쓰지 않고 내용을 함께 쓴다. `alternatives`는 선택지마다 구성, 장점, 단점을 쓰고, 결과 문장이나 코드가 달라지면 예시를 넣는다 |
| `files` | CTO가 수정할 파일의 저장소 기준 상대 경로. 코드 구현은 승인 후 일반 작업 흐름으로 진행한다 |
| `blocking` | 현재 작업이 이 결정에 의존하면 `true` |

`decision.json`
```json
{ "decision": "approved", "note": "사용자의 추가 요청이나 반려 사유" }
```

## 5. 대기 중의 작업

- `blocking: true`인 새 제안이 있으면 hook이 `🕓 승인 대기`로 기록한다. 그 결정에 의존하는 작업은 멈춘다. 의존하지 않는 작업은 계속할 수 있다.
- `blocking: false`인 제안은 현재 작업을 멈추지 않는다. 승인 요청은 사용자에게 전달한다.

## 6. 한계

- hook은 수정 대상 파일만 확인한다. **수정 내용이 승인한 내용과 같은지는 판정하지 못한다.** `git diff`로 확인한다.
- `applied` 보고에 적은 파일이 실제로 바뀌었는지는 확인하지 못한다.
- Bash 차단은 명령 문자열 검사라 스크립트 실행 같은 우회를 막지 못한다.
- 승인된 제안으로도 파일 삭제·이동은 할 수 없다(Bash 차단). 메인 세션에서 처리한다.
- hook은 메인 세션의 수정을 검사하지 않는다. 결정을 정확히 옮겨 적었는지도 확인하지 못한다.
- 의존 작업을 멈추는 것은 에이전트 지시로 적용한다. PL·PA 호출을 hook으로 차단하지 않는다.
