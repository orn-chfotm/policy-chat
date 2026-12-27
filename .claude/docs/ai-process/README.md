# 작업 절차 문서

루트 `.claude/`는 여러 프로젝트가 똑같이 쓰는 공통 설정이다. 이 폴더는 역할과 작업 절차를 정한다. 업무·설계 문서는 프로젝트의 `docs/README.md`에 있는 읽기 기준을 따른다.

## 1. 읽는 범위

아래 절만 읽는다. `^## `을 검색해 절의 위치를 찾고 그 부분만 읽는다. 지시서나 읽은 절이 다른 절을 가리킬 때만 더 읽는다.

| 역할 | 읽을 절 |
|---|---|
| 메인 세션 | 01 전체, 02의 1·5·6·7절, 03의 1·2·4·6절, 04 전체(제안이 있을 때) |
| PM | 02의 6·7절, 03의 2·4·6절 |
| Design | 03의 2·4절 |
| CTO | 02의 3절, 03의 2절, 04 전체 |
| PL | 02의 1~3절·6~9절, 03의 1·2·4·6절 |
| PA | 02의 1절 5항·4절·8절·9절, 03의 2절, 05 전체 |
| Reviewer | 02의 1절 8항·6절·9절, 03의 2·4절, 05 전체 |

| 문서 | 내용 |
|---|---|
| [01-roles](01-roles.md) | 역할과 권한 |
| [02-workflow](02-workflow.md) | 작업 흐름 |
| [03-step-feedback](03-step-feedback.md) | 단계 피드백 |
| [04-cto-approval](04-cto-approval.md) | CTO 제안과 사용자 승인 |
| [05-code-language](05-code-language.md) | 소스 코드의 언어 |

## 2. 새 프로젝트에 적용

1. 루트 `.claude/`를 복사한다. `settings.local.json`은 개인 설정이라 뺀다. `.claude/` 안은 고치지 않는다. 대상에 이미 `.claude/settings.json`이 있으면 덮어쓰지 말고 `hooks`를 합친다.
2. 루트에 `harness.config.json`을 만든다. 없거나 잘못되면 hook이 커밋·병합을 차단하고, PL·PA 단계를 성공으로 기록하지 않으며, 서브에이전트의 파일 쓰기도 막는다.
   ```json
   {
     "branches": { "integration": "develop", "release": "main" },
     "testRequiredDirs": ["backend", "frontend"]
   }
   ```
   - `branches`: 작업을 모으는 브랜치와 안정 브랜치. 리뷰를 통과한 내용만 들어간다.
   - `testRequiredDirs`: 변경하면 테스트 통과가 필수인 폴더. 실제로 있는 폴더를 끝에 `/` 없이 적는다.
   - `protectedDirs`(선택): 공통 보호 경로 말고도 CTO만 고칠 수 있게 할 폴더. 코드 규칙을 `<코드 폴더>/docs/`에 두는 프로젝트는 그 폴더를 적는다.
3. 루트 `CLAUDE.md`에 프로젝트 소개와 아래 규칙을 적는다.
   ```markdown
   - 구현 작업은 [작업 절차](.claude/docs/ai-process/02-workflow.md)에 따라 역할 에이전트를 호출해 진행한다.
   - `develop`·`main` 병합과 push는 사용자 확인 후에 한다.
   - 커밋 메시지와 PR 본문에 AI 서명을 넣지 않는다.
   ```
4. `docs/README.md`에 역할이 찾는 절을 만든다: 원본 자료·결정·미결 문서의 위치, 작업 전 읽기 기준, 리뷰 기준, 필수 리뷰 대상, 로컬 실행.
5. 위 파일을 커밋한다. PA는 커밋된 내용으로 만든 worktree에서 일하므로 커밋하지 않으면 규칙과 설정이 없다.
   - 커밋이 없는 새 저장소: 안정 브랜치에 첫 커밋으로 넣고, 거기서 통합 브랜치를 만든다. hook은 저장소의 첫 커밋만 허용한다.
   - 기존 저장소: 통합 브랜치가 없으면 안정 브랜치에서 만든다. 통합 브랜치에서 `develop-harness`를 만들어 커밋하고, 리뷰를 통과한 뒤 병합한다. 통합 브랜치에 바로 커밋하면 hook이 차단한다.
6. 새 세션에서 역할을 한 번 호출해 `docs/reports/steps/<role>/`에 기록이 남는지 확인한다.

Node.js와 git이 필요하다. Windows에서는 `git config core.longpaths true`를 실행한다([이유](02-workflow.md)). 디자인 시안 캡처는 Windows와 macOS의 Edge·Chrome 기본 설치 경로만 찾는다(Edge 우선, `.claude/hooks/steps/design.js`).

## 3. git에 올리지 않는 폴더

hook이 폴더를 만들 때 안에 `.gitignore`를 함께 둔다. 이 PC의 에이전트가 쓰는 기록이라 공유하지 않는다.

| 폴더 | 내용 |
|---|---|
| `worktrees/` | PA가 작업하는 격리 폴더 |
| `docs/reports/steps/` | 단계 기록과 리뷰 통과 기록 |
