# Policy Chat

사내 규정을 근거로 답하는 AI 챗봇. 관리자가 게시글과 청크를 검수·발행하고, 발행된 글만 검색해 답한다.

이 파일과 `docs/`는 프로젝트 전체 내용만 다룬다. 코드 규칙은 각 폴더의 `CLAUDE.md`와 `.claude/rules/`에 있다.

## 구성

| 폴더 | 내용 | 규칙 |
|---|---|---|
| `policy-chat-backend/` | Java 단일 프로젝트(업무 + AI) | [CLAUDE.md](policy-chat-backend/CLAUDE.md) |
| `policy-chat-admin-frontend/` | 관리자 웹(Next.js) | [CLAUDE.md](policy-chat-admin-frontend/CLAUDE.md) |
| `policy-chat-user-frontend/` | 테스트용 채팅(React + Vite) | [CLAUDE.md](policy-chat-user-frontend/CLAUDE.md) |
| `docs/project/` | 업무·설계 문서 | [docs/README.md](docs/README.md) |
| `docs/reference/` | 기술서 원본, 화면 이미지 | |
| `docker-compose.yml`, `docker/` | 로컬 실행 환경 | [Docker 배포](docs/project/infra/docker/01-deployment.md) 3절 |
| `.claude/` | 여러 프로젝트가 함께 쓰는 에이전트, hook, 작업 절차. 이 프로젝트에만 맞는 내용은 넣지 않는다 | [작업 절차](.claude/docs/ai-process/README.md) |
| `harness.config.json` | hook이 읽는 이 프로젝트의 브랜치 이름, 테스트 필수 폴더 | |

## 작업 기준

- 구현 작업은 [작업 절차](.claude/docs/ai-process/02-workflow.md)에 따라 역할 에이전트를 호출해 진행한다.
- 작업 전 [docs/README.md](docs/README.md)의 읽기 기준에서 범위에 맞는 문서를 읽는다.
- 기술서와 [결정](docs/project/overview/03-decisions.md)이 다르면 결정을 따른다. 근거가 없는 내용은 추측하지 않고 [미결 사항](docs/project/overview/02-open-questions.md)에 올려 사용자에게 확인한다.
- 문서를 추가·이동하면 `docs/README.md`나 해당 폴더 `CLAUDE.md`의 목록도 고친다.
- 식별자는 영어, 주석·문서화 문자열은 한글로 쓴다([기준](.claude/docs/ai-process/05-code-language.md)).

## Git

- `develop`에서 작업별 `develop-<topic>` 브랜치를 만든다([절차](.claude/docs/ai-process/02-workflow.md)). `develop`·`main` 병합과 push는 사용자 확인 후에 한다.
- 커밋 메시지와 PR 본문에 AI 서명을 넣지 않는다. hook이 차단한다.
