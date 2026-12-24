# 하네스 공통화 재리뷰 (harness-common r2)

- 대상 1: `develop-harness-common` 4b1677218608ba41f8aee5c8deca631566e9ac6d (`git diff efccf96..4b16772`, 7개 파일)
- 대상 2: cashnest `develop-harness` c90bc00d467ff06fda4c2448af7aa3d09f43b56f (`git diff 6ce955f..c90bc00`, 8개 파일)
- 판정: 통과. 필수 0건, 권장 1건. [1차 리뷰](2026-12-24-harness-common.md)의 권장 6건은 모두 해결됐다.
- 두 저장소의 `.claude` tree는 e4370e8d67ff9fc6222740f1e349d1ffe4af49ac로 같다.

## 1차 지적의 해결 여부

| 번호 | 결과 | 근거 |
|---|---|---|
| 1. 비정규 표기로 보호가 꺼짐 | 해결 | `isDir`가 `./`, `/.`, `//`, `..`, 절대 경로, `.`을 거부한다. r6.txt의 8건 통과 |
| 2. 보호 폴더 자체를 지우는 명령 | 해결 | 공통 패턴과 `protectedDirs`가 모두 폴더 자체를 잡는다. r6.txt의 차단 7건 통과 |
| 3. 역할 지침의 보호 경로 목록 | 해결 | pa.md, design.md, cto.md description에 추가 |
| 4. 설정 오류의 결과 설명 | 해결 | 공통 README 2절에 추가 |
| 5. 계약 문서 위치 | 해결 | `docs/README.md`를 따르도록 일반화 |
| 6. cashnest 주석 변환 규칙 | 해결 | `docs/README.md:74`에 구현자 쪽 규칙 추가 |

## 권장 지적

1. `.claude/hooks/guard-protected.js:127` - `protectedDirs` 검사가 부분 문자열 비교에서 앞 경계가 있는 정규식으로 바뀌면서, 중괄호로 시작하는 `rm {server/docs/a.md,b}` 같은 명령은 더 이상 잡지 않는다. 공통 패턴은 전부터 같은 한계가 있다. Bash 검사는 휴리스틱이고 병합 전 `git diff` 확인이 남아 있어 병합을 막을 문제는 아니다.
   - 수정: 앞 경계 문자에 `{`, `,`와 백틱을 더한다. 공통 패턴도 같이 고친다.

## 새 정규식의 오탐과 누락

패턴 부분만 꺼내 경로 문자열에 대조했다. 명령을 hook에 넣어 실행한 결과는 아니다.

| 경로 | 매칭 |
|---|---|
| `D:/project/easy-policy-chat/worktrees/agent-1`, `D:/x/cashnest/worktrees/agent-1` | 안 됨(PL의 정리 명령을 막지 않음) |
| `worktrees/agent-1/cashnest-backend/docs`, `D:/x/cashnest-backend/docs` | 됨 |
| `cashnest-backend/docs*`, `docs/project*` | 됨 |
| `my-cashnest-backend/docs`, `docs/project-x`, `docs/reports/project`, `cashnest-backend/src/docs` | 안 됨 |
| `D:/x/cashnest/.claude/worktrees/harness` | 됨 |

- 읽기 명령은 `FILE_WRITE`와 함께 걸릴 때만 막으므로 그대로 허용된다. r6.txt의 `ls server/docs` 허용으로 확인했다.
- 마지막 행 때문에 cashnest의 옛 위치 worktree(`.claude/worktrees/harness`)는 서브에이전트가 `rm`으로 지울 수 없다. 1차 최종본에서도 같았다. 병합 뒤 메인 세션이 정리하면 된다.

## 실행 증거

- 다시 실행하지 않고 인용했다: r6.txt 53건, r5.txt 63건, r4-*.txt 6묶음(2026-12-24 14:09~14:11), 모두 통과.
- 이 파일들에는 커밋이 적혀 있지 않고 4b16772 커밋(14:13)보다 먼저 만들어졌다. 같은 hook 내용으로 실행했다는 것은 지시서의 설명이다. r6.txt에서 새 동작의 사례가 모두 통과한 것과는 맞는다.
- r-cash.txt 25건 통과(14:17). 파일에 c90bc00의 전체 해시가 적혀 있고 `.claude` tree가 같다. 1차에서 독립 확인하지 못한 항목이 해소됐다.
- 앱 코드 변경이 없어 빌드·테스트는 실행하지 않았다.
