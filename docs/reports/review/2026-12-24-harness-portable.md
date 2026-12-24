# 공통 하네스 분리(harness-portable) 리뷰

- 대상: `develop-harness-portable` `2a43fa784d28d04197da046186870ab6736ff669` (기준 `develop` `d3db6ed`)
- 결과: 실패. 필수 1건, 권장 4건
- 시작·종료 때 브랜치 HEAD가 지시서와 같았고 작업 폴더에 변경이 없었다.

## 필수

### 1. 첫 커밋 예외가 새 저장소가 아닌 곳에도 적용된다

- 위치: `.claude/hooks/guard-unreviewed.js:121`
- 원인: 보호 브랜치의 로컬 ref가 없으면 첫 커밋으로 본다. 저장소에 커밋이 있어도 로컬에 그 브랜치가 없으면 조건이 참이다. hook은 명령을 실행하기 전에 검사하므로, 같은 명령에서 브랜치를 만드는 경우도 해당한다.
- 통과하는 예: `main`만 받은 새 clone에서 `git checkout -b develop origin/develop && git commit -m x`. `commit` 자리에 `cherry-pick`, `rebase`, `revert`, `am`이 와도 같다. 변경 전에는 `switched` 값이 보호 브랜치라 차단했다.
- 수정점: 저장소에 커밋이 하나도 없을 때만 예외로 둔다. 예: `git rev-list -n 1 --all`이 성공하고 출력이 비어 있을 때. 예외는 `commit`에만 적용한다. 위 명령의 차단 사례와 빈 저장소의 통과 사례를 시험에 넣는다.
- 확인 방법: 코드 추적. Reviewer hook이 git 쓰기 명령이 든 문자열을 차단해 직접 실행하지 않았다.

## 권장

### 2. 프로젝트 밖 worktree에서 연 세션은 보호가 약해진다

- 위치: `.claude/hooks/guard-protected.js:78`
- 원인: `CLAUDE_PROJECT_DIR`이 프로젝트 밖 worktree(예: `D:/wt/x`)면 `projectRoot()`가 메인 폴더를 돌려준다. cwd가 그 worktree의 하위 폴더이면 `roots`에 worktree 루트가 없어 경로를 벗기지 못한다. `^docs/project/`, `^docs/reference/`, `docs/README.md`, `harness.config.json` 검사가 빠진다. `CLAUDE.md`와 `.claude/`는 계속 막힌다.
- 확인: 루트가 메인 폴더이고 cwd가 `D:/wt/x/server`일 때 `D:/wt/x/docs/project/a.md` 쓰기는 종료 코드 0이다. 변경 전에는 이 세션의 루트가 `D:/wt/x`로 남아 종료 코드 2였다. 실제 외부 worktree는 만들지 않고 두 조건을 나눠 확인했다.
- 수정점: `roots`에 `CLAUDE_PROJECT_DIR` 원래 값도 넣는다.

### 3. 기존 `.claude/worktrees/`의 작업 폴더가 병합 뒤 문제가 된다

- 위치: `.gitignore:13`
- 원인: 지금 `harness`, `indexing` worktree가 `.claude/worktrees/`에 있다. 병합하면 무시 규칙이 없어져 `git status`에 나타나고 `git add .`에 섞일 수 있다. 새 hook은 그 안의 서브에이전트 쓰기를 모두 막는다(코드 파일 쓰기에서 종료 코드 2 확인).
- 수정점: 병합 전에 `harness`는 제거하고 `indexing`은 `git worktree move`로 `worktrees/indexing`에 옮긴다. 옮기기 전까지는 `.claude/worktrees/` 무시 규칙을 남긴다.

### 4. 새 프로젝트 적용 절차에 커밋 단계가 없다

- 위치: `.claude/docs/ai-process/README.md:46`
- 원인: 2절에 통합 브랜치 준비와 하네스 파일 커밋이 없다. worktree는 HEAD에서 만들어지므로 커밋하지 않은 `.claude/`, `CLAUDE.md`, `docs/README.md`는 PA 폴더에 없다. 이미 커밋이 있는 저장소에서는 통합 브랜치에 바로 커밋하면 방금 복사한 hook이 막는다.
- 수정점: 4항과 5항 사이에 커밋 단계를 넣는다. 새 저장소는 통합 브랜치의 첫 커밋으로, 기존 저장소는 `develop-<topic>`에 커밋하고 리뷰를 받아 병합한다고 적는다.

### 5. 채팅의 테스트 예외 설명이 사라졌다

- 위치: `policy-chat-user-frontend/.claude/rules/01-stack-and-structure.md:12`
- 원인: "채팅은 테스트 도구를 정하지 않아 빌드로 확인한다"가 `pa.md`와 `03-step-feedback.md`에서 지워졌고 다른 곳에 없다. `testRequiredDirs`로 `na`는 허용되지만 이유와 대신할 확인 방법이 남지 않는다.
- 수정점: 채팅 규칙 문서에 이 문장을 옮긴다.

## 확인한 것

- 리뷰 기준, 필수 리뷰 대상, 로컬 실행, 라이브러리·라이선스 기준은 `docs/README.md`와 코드 폴더 규칙에 남아 있다. 사라진 규칙은 5번뿐이다. 관리자 FE의 `npm test`와 BE의 Gradle 실행법은 각 규칙 문서에 있다.
- `.claude/`에 남은 이 프로젝트의 용어는 예시 문장뿐이다.
- 옮긴 문서의 상대 링크 192개를 검사했다. 끊긴 것은 없다(README의 `CLAUDE.md` 예시 안 링크 1개는 루트 기준이라 정상).
- `rel()`: 메인, `worktrees/<이름>`, 하위 폴더 cwd, 대소문자가 다른 경로, `..` 경로를 이전 hook과 비교했다. Git Bash 경로(`/d/...`)의 Write는 이전에 통과했고 이제 막힌다.
- `mainRoot()`: 실제 worktree의 루트와 하위 폴더에서 메인 폴더의 같은 위치를 돌려준다.
- `worktrees/`와 `docs/reports/steps/`는 커밋에 없고 무시된다.
- 요구 5번 문구는 `CLAUDE.md`에 있다. 요청과 관계없는 변경은 찾지 못했다.

## 실행 증거

- 재사용: `r4-*.txt` 6묶음(모두 통과), `r5.txt`(52건 통과). 새 세션 확인은 메인 세션의 보고와 `shop-e2e`에 남은 기록 파일을 근거로 했다.
- 추가 실행: `hooktest5.js`를 리뷰 대상 hook으로 다시 돌려 52건 통과를 확인했다. 1번 사례가 시험에 있는지 보면서 재현성을 확인하려는 목적이었고, 그 사례는 없었다.
- 앱 코드 변경이 없어 빌드·테스트는 돌리지 않았다.

## 참고

메인 폴더의 `.claude/docs/document/`에 git에 없는 PDF(시스템 기획서)가 있다. 병합해도 옮겨지지 않으므로 `docs/reference/document/`로 직접 옮겨야 한다.
