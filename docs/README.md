# 문서 안내

기준 원본: [사내 규정 AI 챗봇 일반 RAG 개발 기술서 v6.0](../.claude/docs/document/rag-technical-spec-v6.0.md)

- `docs/project/`는 기술서를 영역과 기술별 폴더로 나눈 문서다. 각 문서 첫머리에 근거 절(§)을 적었다.
- 기술서에 적힌 Qwen 모델은 운영 모델이다. 로컬은 `qwen3.5:4b`를 쓴다.
- 기술서와 달라진 [결정](project/overview/03-decisions.md)은 기술서보다 우선한다.
- 기술서에 없는 내용은 추측해 채우지 않는다. [미결 사항](project/overview/02-open-questions.md)에 올리고 사용자에게 확인한다.

## 프로젝트 문서

### overview — 개요

| 문서 | 내용 |
|---|---|
| [overview/01-overview](project/overview/01-overview.md) | 목표, 최종 결정, 용어, MVP 범위, 일정 |
| [overview/02-open-questions](project/overview/02-open-questions.md) | 확인이 필요한 미결 사항 |
| [overview/03-decisions](project/overview/03-decisions.md) | 기술서와 달라진 사용자 결정 |

### architecture — 구조·기술 선택

| 문서 | 내용 |
|---|---|
| [architecture/01-system](project/architecture/01-system.md) | 구성도, 서비스 책임, 경계 규칙 |
| [architecture/02-tech-stack](project/architecture/02-tech-stack.md) | 버전 정책, 검색 엔진 선정 |
| [architecture/03-license](project/architecture/03-license.md) | 무료 사용 기준, 라이선스, 릴리스 체크 |

### backend — 업무 기능·API

| 문서 | 내용 |
|---|---|
| [backend/01-api-contract](project/backend/01-api-contract.md) | API, 내부 계약, 답변 응답, SSE |
| [backend/02-post-and-chunking](project/backend/02-post-and-chunking.md) | 게시글 작성·복제, 파싱, 청킹, 승인 |
| [backend/03-indexing-and-publication](project/backend/03-indexing-and-publication.md) | 색인 Job, 검증, 발행 전환, 복구 |

### database — 저장소

| 문서 | 내용 |
|---|---|
| [database/postgresql/01-data-model](project/database/postgresql/01-data-model.md) | 테이블, 상태, 정합성, 복제 |
| [database/elasticsearch/01-index](project/database/elasticsearch/01-index.md) | 인덱스, mapping, Basic 기능 범위 |

### ai — 모델·RAG

| 문서 | 내용 |
|---|---|
| [ai/ollama/01-models](project/ai/ollama/01-models.md) | 환경별 모델, Ollama 호출, 프롬프트 규칙 |
| [ai/rag/01-query](project/ai/rag/01-query.md) | Hybrid Search, RRF, 문맥 구성, 권한 재검증 |

### frontend — 화면

| 문서 | 내용 |
|---|---|
| [frontend/01-admin](project/frontend/01-admin.md) | 관리자 웹 기능과 연동 |
| [frontend/02-chat](project/frontend/02-chat.md) | 테스트용 채팅 |

### infra — 배포·서버

| 문서 | 내용 |
|---|---|
| [infra/docker/01-deployment](project/infra/docker/01-deployment.md) | 컨테이너, Compose, 로컬 환경 |
| [infra/server/01-capacity](project/infra/server/01-capacity.md) | 서버 사양, 자원 예산, 처리량 목표 |
| [infra/server/02-operation](project/infra/server/02-operation.md) | 모니터링, 백업·복구 |

### quality — 보안·테스트

| 문서 | 내용 |
|---|---|
| [quality/01-security](project/quality/01-security.md) | 보안 규칙 |
| [quality/02-test](project/quality/02-test.md) | 수용 기준, 시험 시나리오, 도구 |

## 영역별 구현 규칙

업무 내용은 `docs/project/`에, 코드 작성 규칙은 각 코드 폴더의 `.claude/rules/`에 둔다. 그 폴더의 파일을 다룰 때 자동으로 읽힌다. 목록은 각 `CLAUDE.md`에 있다.

| 폴더 | 내용 |
|---|---|
| [policy-chat-backend](../policy-chat-backend/CLAUDE.md) | Java 단일 프로젝트(업무 + AI) |
| [policy-chat-admin-frontend](../policy-chat-admin-frontend/CLAUDE.md) | 관리자 웹(Next.js) |
| [policy-chat-user-frontend](../policy-chat-user-frontend/CLAUDE.md) | 테스트용 채팅(React + Vite) |

## 작업 전 읽기 기준

`overview/`와 `architecture/01-system`은 공통으로 읽고, 나머지는 작업 범위에 맞는 것만 읽는다. 코드를 쓸 때는 해당 폴더의 구현 규칙도 읽는다. 표의 경로는 `docs/project/` 기준이다.

| 작업 범위 | 문서 |
|---|---|
| 게시판·게시글·청크 편집 | `backend/01`, `backend/02`, `database/postgresql/` |
| 색인·발행 | `backend/01`, `backend/03`, `database/`, `ai/ollama/` |
| 검색·답변 | `backend/01`, `database/elasticsearch/`, `ai/` |
| 관리자 화면 | `backend/01`, `backend/02`, `frontend/01` |
| 채팅 화면 | `backend/01`, `frontend/02` |
| 배포·성능 | `infra/`, `ai/ollama/`, `quality/02` |
| 권한·보안·테스트 | `quality/`, `ai/rag/` |
| 라이브러리 추가 | `architecture/02`, `architecture/03` |

## 작업 절차 문서

작업 절차 문서(`ai-process/`)는 아래 절만 읽는다. 업무·설계 문서는 위의 작업 전 읽기 기준을 따른다. `^## `을 검색해 절의 위치를 찾고 그 부분만 읽는다. 지시서나 읽은 절이 다른 절을 가리킬 때만 더 읽는다.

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
| [01-roles](ai-process/01-roles.md) | 역할과 권한 |
| [02-workflow](ai-process/02-workflow.md) | 작업 흐름 |
| [03-step-feedback](ai-process/03-step-feedback.md) | 단계 피드백 |
| [04-cto-approval](ai-process/04-cto-approval.md) | CTO 제안과 사용자 승인 |
| [05-code-language](ai-process/05-code-language.md) | 소스 코드의 언어 |
