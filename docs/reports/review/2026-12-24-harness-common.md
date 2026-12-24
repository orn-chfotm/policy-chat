# 하네스 공통화 리뷰 (harness-common)

- 대상 1: `develop-harness-common` efccf96603a1507dd54f38d95446b6abcb59a17f (`git diff develop...develop-harness-common`, 12개 파일)
- 대상 2: cashnest `develop-harness` 6ce955fbbf3bb0f4cf933f8059d042ba6e6dddf5 (`git diff develop...develop-harness`, 35개 파일)
- 판정: 통과. 필수 0건, 권장 6건
- 두 브랜치의 커밋과 깨끗한 작업 트리는 시작과 끝에 확인했다.

## 권장 지적

1. `.claude/hooks/lib/project.js:35` - `protectedDirs`에 `./docker`, `docker/.`, `docker//.`, `docs/../docker`처럼 적으면 설정 검사는 통과하지만 보호가 조용히 꺼진다. 폴더가 있는지는 `path.join`으로 확인하고, 보호 판정은 적힌 문자열 그대로 `startsWith`로 비교하기 때문이다. 메모리에서 설정만 바꿔 `isProtected`를 실행해 확인했다(`docker`는 true, 위 네 표기와 `../harness-common/docker`는 false). "설정이 잘못되면 오류를 던진다"는 같은 파일의 원칙과 다르다. 두 프로젝트의 현재 설정은 정상 표기라 영향이 없어 권장으로 둔다.
   - 수정: 폴더 항목은 `path.posix.normalize(v) === v`이고 `.`, `..`로 시작하지 않으며 절대 경로가 아닐 때만 받는다. `testRequiredDirs`도 같은 검사를 쓰므로 함께 적용한다. `hooktest6.js`에 `./server/docs` 차단 사례를 넣는다.
2. `.claude/hooks/guard-protected.js:127` - Bash 검사는 폴더 뒤에 `/`가 있을 때만 잡는다. 코드상 `rm -rf server/docs`처럼 보호 폴더 자체를 지우거나 옮기는 명령은 걸리지 않는다. 공통 보호 경로(`docs/project` 등)와 cashnest의 옛 hook도 같았으므로 이번에 약해진 것은 아니다. 실행으로 확인하지는 않았다.
   - 수정: 폴더 이름 뒤를 `/`, 공백, 따옴표, 명령 구분자, 문자열 끝까지 인정한다. 공통 패턴도 같이 고친다.
3. `.claude/agents/pa/pa.md:17`, `.claude/agents/design/design.md:35` - 보호 경로 목록에 `protectedDirs`가 없다. 01-roles와 cto.md 본문에는 있다. cashnest의 옛 지침에는 "각 영역 `docs/`"가 있었다. `.claude/agents/cto/cto.md:3`의 description에도 없다.
   - 수정: 목록에 "`harness.config.json`의 `protectedDirs`에 적은 폴더"를 더한다.
4. `.claude/docs/ai-process/README.md:30` - 설정이 없거나 잘못됐을 때의 결과로 커밋·병합 차단과 PL·PA 판정만 적혀 있다. 이제 서브에이전트의 일반 코드 쓰기도 막힌다.
   - 수정: "서브에이전트의 파일 쓰기도 차단한다"를 더한다.
5. `.claude/docs/ai-process/02-workflow.md:61` - 계약 문서 위치가 `docs/project/<영역>/NN-주제.md`로 고정돼 있다. cashnest는 `docs/project/NN-주제.md`를 쓰고 `docs/README.md`의 파일 이름 규칙도 그렇다. 공통본과 프로젝트 문서가 어긋난다.
   - 수정: "`docs/project/` 아래, `docs/README.md`의 파일 이름 규칙에 따라"로 일반화한다.
6. `cashnest:docs/README.md:74` - 변환이 끝난 영역에서 남은 영어 주석을 "그 파일을 고치는 작업에서 한글로 바꾼다"는 구현자 쪽 규칙이 빠지고 리뷰어 쪽 지적 규칙만 남았다.
   - 수정: 같은 칸에 그 문장을 더한다.

## 확인한 내용

### 대상 1
- 보호 우회: 대소문자, 역슬래시, worktree 경로는 시험으로 확인했다. `..`은 `rel()`의 `path.posix.normalize`와 Bash의 `cleanCmd`가 접는 것을 코드로 확인했다.
- 설정 오류: 형식 오류와 없는 폴더는 쓰기를 막고 읽기는 허용한다. 예외는 권장 1번이다. `harness.config.json` 자체는 공통 보호 경로로 먼저 판정되므로 설정이 깨져도 CTO가 승인된 제안으로 고칠 수 있다(코드로 확인).
- 기존 보호: 공통 패턴은 바뀌지 않았고 `protectedDirs`는 추가 조건으로만 붙었다. `protectedDirs`를 생략하면 기존과 같다.
- policy-chat과의 정합: 백엔드·관리자·사용자 프런트엔드의 `CLAUDE.md`가 모두 `.claude/rules/` 목록을 적고 있어 "`CLAUDE.md`와 거기 적힌 규칙 문서"라는 표현이 맞는다. `.claude/rules/`는 공통 패턴으로 보호된다.

### 대상 2
- `.claude` tree 해시가 두 저장소에서 같다: f5fb1f30ee2d6c8da9ab8b0b3f468fe03554138d
- 남은 고유 규칙: 리뷰 기준 표, 필수 리뷰 대상(데이터 소유권 검증, 금액 계산), 로컬 실행(아키텍처 8절이 실제로 있음), 영역 docs 보호(`protectedDirs`), 주석 변환 상태. 일부 빠진 것은 권장 6번이다.
- 옛 cto.md의 FE 개선 후보 관리 규칙은 `cashnest-frontend/docs/roadmap/01-future-improvements.md:83`이 대신한다.
- 금액 계산은 옛 문서에서 테스트 사전 검토 대상이었고 필수 리뷰 대상 목록에는 없었다. 지금은 `docs/README.md`의 필수 리뷰 대상이 되어 두 가지에 모두 적용된다. 규칙이 강해진 것이다.
- 링크: `docs/reports/`를 뺀 추적 md의 상대 링크를 검사했다. 실제로 깨진 링크는 없다. 검출된 1건은 공통 README의 코드 블록 안에 있는 루트 `CLAUDE.md`용 예시다.
- `.gitignore`: `worktrees/`는 위치와 관계없이 적용되어 새 `worktrees/`와 옛 `.claude/worktrees/`를 모두 제외한다(`git check-ignore`로 확인).
- 옛 경로(`docs/ai-process`)는 `docs/reports/`를 뺀 문서에 남아 있지 않다.

## 실행 증거

기록 파일(r4~r6)에 커밋과 명령이 없어 아래는 efccf96의 hooks 폴더로 다시 실행했다.

| 시험 | 결과 |
|---|---|
| `hooktest6.js` | 33건 통과 |
| `hooktest5.js` | 63건 통과 |
| `hooktest4.js protected` | 통과 |

- `hooktest4.js`의 나머지 다섯 묶음은 다시 실행하지 않고 기록(r4-*.txt, 2026-12-24 13:52~13:53, 모두 통과)을 인용한다. 이번 diff는 `guard-unreviewed.js`를 바꾸지 않았다.
- `cashtest.js` 25건은 결과 파일이 없어 지시서의 보고만 있다. 다시 실행하려면 복제본을 새로 만들어야 해서 실행하지 않았다. `.claude` tree가 같으므로 위 시험은 cashnest의 hook에도 해당한다.
- 앱 코드 변경이 없어 빌드·테스트는 실행하지 않았다.

## 기타

`cashnest:docs/README.md`의 폴더 구조 표는 가운데 빈 줄 때문에 둘로 끊긴다. 이번 변경 전부터 있던 것이라 지적에 넣지 않았다.
