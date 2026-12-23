# 미결 사항

> 기술서 v6.0에 없거나 서로 맞지 않아 임의로 정하지 않은 항목이다. 답이 정해지면 해당 문서에 반영하고 여기에서 지운다.

## 1. 로컬 환경

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-01 | 로컬 `qwen3.5:4b`의 `num_ctx` 등 실행 값은? | 기술서 값(`num_ctx` 8192, `num_predict` 400, `temperature` 0.1)은 운영 예시다 | [ai/ollama/01-models](../ai/ollama/01-models.md) |

## 2. 프로젝트 구성·기술

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-05 | PDFBox, Tabula-java, TanStack Query, dnd-kit, PDF.js의 버전은? | Tabula-java 최신 1.0.5는 PDFBox 2.0.24에 의존한다. PDFBox 최신은 3.0.8, 2.x 최신은 2.0.37이라 Tabula를 쓰면 2.x로 맞추는 안을 검토해야 한다. 파싱 구현 때 정한다. FE 항목은 각 프로젝트 생성 때 정한다 | [architecture/02-tech-stack](../architecture/02-tech-stack.md) |

## 3. 데이터 모델

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-07 | `boards.status`, `parse_jobs.state`의 값과 컬럼 길이는? | 컬럼만 있고 값 정의가 없다 | [database/postgresql/01-data-model](../database/postgresql/01-data-model.md) |

## 4. API·동작

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-10 | 명확화 질문을 반환할 때의 `status` 값은? | `ANSWERED`, `NO_EVIDENCE`, `CONFLICT`만 나온다 | [backend/01-api-contract](../backend/01-api-contract.md), [ai/rag/01-query](../ai/rag/01-query.md) |
| Q-15 | PDF parser를 어떻게 격리하는가? | 보안 항목은 parser 격리를 요구하는데 단일 프로젝트라 방식이 정해지지 않았다 | [quality/01-security](../quality/01-security.md), [backend/02-post-and-chunking](../backend/02-post-and-chunking.md) |
| Q-16 | 문맥 확장 청크는 ES와 PostgreSQL 중 어디에서 조회하는가? | "제한 조회", "ID 직접 get 우회 금지"만 있다 | [backend/01-api-contract](../backend/01-api-contract.md), [ai/rag/01-query](../ai/rag/01-query.md) |
| Q-19 | 드래그 앤 드롭은 부모-자식 연결(`parent_id`)이다. 부모-자식이 아닌 관계(예: 경조사휴가 → 공통 신청 절차)도 같은 화면에서 연결할 때 조작 방식과 종류(공통/예외/참조) 선택은? | 두 연결을 같은 동작으로 처리하면 구별할 수 없다. 화면 설계 때 정한다 | [frontend/01-admin](../frontend/01-admin.md), [backend/02-post-and-chunking](../backend/02-post-and-chunking.md) |

## 5. 수치

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-13 | 청크 토큰 수를 세는 tokenizer는? | 300~800 토큰의 기준 모델이 없다 | [backend/02-post-and-chunking](../backend/02-post-and-chunking.md) |
| Q-14 | lease 시간, heartbeat 주기, 재시도 횟수, 파일 수·크기 제한, history 길이, queue 크기, timeout은? | 존재만 정해졌고 값이 없다 | [backend/01-api-contract](../backend/01-api-contract.md), [backend/03-indexing-and-publication](../backend/03-indexing-and-publication.md), [infra/server/01-capacity](../infra/server/01-capacity.md) |
| Q-17 | "근거 부족" 판정 기준은? | `isInsufficient()`의 기준이 없다. RRF 점수는 순위 기반이라 관련도의 절대값을 나타내지 않는다 | [ai/rag/01-query](../ai/rag/01-query.md) |
