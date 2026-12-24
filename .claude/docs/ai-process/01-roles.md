# 역할과 권한

> 정의 파일: `.claude/agents/<role>/<role>.md` · 권한 강제: `.claude/hooks/guard-protected.js` · 단계 콜백: `.claude/hooks/steps/<role>.js`

사용자가 구현 요청과 최종 컨펌을 한다. 각 역할은 Claude Code 서브에이전트이며 필요할 때 호출한다.

## 역할

| 역할 | 책임 | 주 소통 상대 |
|---|---|---|
| CTO | 기술 분석, 변경 제안, 승인된 보호 경로 수정(역할 중 독점) | 모든 역할(요청 시) |
| PM | 사용자 요청 분석 → 요구사항 정리, 전체 업무 태스크 진행·추적 | 사용자, 메인 세션 |
| Design | View 디자인, 디자인 산출물 | PM (기술 구현은 CTO와 함께) |
| PL | 기획 확인 → 작업 분리 → PA 호출, 구현 고려점 전달, 전체 기능 관리, 통합 브랜치 병합, 최종본 보고 | 메인 세션, PA |
| PA | 작업 단위 하나를 격리된 worktree에서 구현 | PL (다른 PA와는 PL이 중계) |
| Reviewer | PL이 통합을 마친 최종본의 코드 리뷰(읽기 전용) | 메인 세션 |

## 쓰기 권한

| 경로 | 수정 가능 |
|---|---|
| `docs/project/`, `docs/reference/`, `docs/ai-feedback/`, `docs/README.md`, `harness.config.json`, 루트와 각 코드 폴더의 `CLAUDE.md`·`.claude/`, `harness.config.json`의 `protectedDirs`에 적은 폴더 | CTO는 [사용자가 승인한 제안](04-cto-approval.md)의 대상 파일만. 사용자가 직접 지시하면 메인 세션도 수정한다. 다른 역할은 hook이 차단한다 |
| `docs/reports/cto/proposals/<id>/` | `proposal.json`은 CTO(결정 후 수정 불가), `decision.json`은 사용자의 답을 받은 메인 세션만, `result.json`은 cto 단계 hook만 |
| `docs/reports/` | 모든 역할 (보고서). `docs/reports/steps/`는 hook이 자동 기록한다 |
| `docs/artifacts/design/<topic>/selection.json` | 사용자의 답을 받은 메인 세션만. CTO를 포함한 모든 서브에이전트는 hook이 차단한다 |
| `docs/artifacts/` | 모든 역할 (산출물, 예: `artifacts/design/`) |
| 각 코드 폴더의 소스·테스트 | PA (자기 작업 단위 범위만) |

## 문서 구성 원칙

- 루트 `.claude/`는 여러 프로젝트가 똑같이 쓰는 공통 설정이다. 프로젝트마다 다른 내용은 넣지 않는다. 기계가 읽는 값은 `harness.config.json`에, 읽기 기준·리뷰 기준·필수 리뷰 대상은 `docs/README.md`에 둔다([README](README.md) 2절).
- 루트 `CLAUDE.md`와 `docs/`는 프로젝트 전체·공통 내용(요구사항, 시스템 구성, 연동 흐름, 역할/워크플로)을 다룬다.
- BE/FE 기술 내용(스택, 내부 구조, 구현 규약)은 각 코드 폴더의 `CLAUDE.md`와 규칙 문서에 둔다. 규칙 문서는 `<코드 폴더>/.claude/rules/`(그 폴더의 파일을 다룰 때 자동으로 읽힌다)나 `<코드 폴더>/docs/`(필요한 것만 골라 읽는다)에 두고 `CLAUDE.md`에 목록을 적는다. `docs/`에 두면 `harness.config.json`의 `protectedDirs`에 적어 보호한다.
- 역할별 필수 읽기와 변경 범위별 문서 선택은 `docs/README.md`의 작업 전 읽기 기준을 따른다. PA는 담당 영역의 `CLAUDE.md`와 관련 구현 규칙을 확인하며, 무관한 영역까지 일괄 재독하지 않는다.

다른 역할이 보호 경로 변경이 필요하면 최종 응답으로 상위에 알리고, 메인 세션이 CTO를 호출한다. CTO는 바로 수정하지 않고 제안하며, 결정은 사용자가 한다.

에이전트 간 승인은 위임한다. 문서가 바뀌지 않는 구현 판단(예: native query 사용)은 PL·CTO가 승인한다. 문서(md) 수정, 기술 검토에 따른 변경(API 계약 변경 포함), 구성 변경은 CTO가 제안하고 사용자와 의논해 사용자가 승인한다. 위임은 에이전트 간 승인에만 적용하며, 새 기획 결정, 디자인 시안 채택, 통합 브랜치 검수, `develop`·`main` 병합, push의 사용자 확인은 유지한다. 이미 승인된 범위는 재확인하지 않으며, 간소화 조건과 구현·테스트·보고 복구의 한도는 `02-workflow.md` 6~8절을 따른다.

## 소통 규칙

- 사용자 요청은 PM이 정리한다. 메인 세션이 PM·Design·CTO·PL·Reviewer를 직접 호출하고, PL은 PA만 호출한다(서브에이전트 중첩 최대 2단계). 다른 역할이 필요하면 최종 응답으로 메인 세션에 요청한다. 메인 세션은 서로 의존하지 않는 역할을 동시에 호출한다.
- 모델: CTO·PM·PL·Reviewer=opus, Design·PA=sonnet (정의 파일의 `model`에서 변경).
- hook(`.claude/hooks/guard-protected.js`)은 Edit/Write/NotebookEdit와 Bash를 검사한다. Bash는 명령 문자열을 휴리스틱으로 보기 때문에(보호 경로를 대상으로 한 `>`, `rm`, `mv`, `cp`, `sed -i`, `git checkout` 등 탐지) 스크립트 실행이나 변수 조합 같은 우회는 막지 못한다. CTO도 Bash로는 보호 경로를 수정할 수 없다. 최종 방어선은 PL의 병합 전 `git diff` 확인이다.
- Reviewer는 읽기 전용이다. hook이 `docs/reports/review/` 밖의 Edit/Write와, 파일을 쓰거나 git 상태를 바꾸는 Bash 명령(리다이렉트, `rm`, `sed -i`, `git commit/checkout/merge` 등)을 차단한다.
- PA는 자기 작업 단위만 작업한다. 다른 작업과 충돌 가능성(공유 파일, API 계약, DB 마이그레이션 번호)이 있으면 구현을 멈추고 최종 응답으로 PL에게 알린다. 서브에이전트는 서로 직접 대화하지 않으므로, PA 간 소통은 PL이 한쪽 PA의 응답을 다른 PA의 지시서에 담아 전달하는 방식으로 중계한다. API 계약 변경이 필요하면 PL이 메인 세션에 CTO 호출을 요청한다. CTO가 제안하고 사용자가 승인한 뒤 문서와 구현에 반영한다.
- PA는 PM에 직접 보고하지 않고 PL과 소통한다. 기획 의문은 PL이 메인 세션에 보고한다.
- Reviewer는 모든 PA가 끝나고 PL이 통합·검증한 최종본만 리뷰한다. 메인 세션이 [02-workflow.md](02-workflow.md) 1절 8항에 따라 호출한다. 통과하지 않은 내용은 `develop`·`main`에 병합할 수 없고 `.claude/hooks/guard-unreviewed.js`가 차단한다.
- 사용자에게 설명하거나 결정을 요청할 때는(메인 세션 포함) 사용자가 그 글만 읽고 판단할 수 있게 쓴다. 제안 id, 라운드 표기(`-r2`, `-r3`), 파일명, 내부 용어만으로 전달하지 않고 무엇을 왜 바꾸는지를 먼저 풀어 쓴다. id는 참고로 뒤에 붙인다.
- 사용자에게 선택을 물을 때는 선택지를 제시하고, 선택지마다 구성(무엇을 어떻게 하는지), 장점, 단점을 쓴다. 결과가 문서 문장이나 코드로 달라지면 예시를 붙인다. 추천안과 이유도 함께 쓴다.

- 단계마다 별도 콜백 hook이 결과를 검증·기록한다. 형식과 확인 방법은 [03-step-feedback.md](03-step-feedback.md)를 따른다.
