# 미결 사항

> 기술서 v6.0에 없거나 서로 맞지 않아 임의로 정하지 않은 항목이다. 답이 정해지면 해당 문서에 반영하고 여기에서 지운다.

## 1. 로컬 환경

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-01 | 로컬 `qwen3.5:4b`의 `num_ctx` 등 실행 값은? | 기술서 값(`num_ctx` 8192, `num_predict` 400, `temperature` 0.1)은 운영 예시다 | [ai/ollama/01-models](../ai/ollama/01-models.md) |

## 2. API·동작

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-10 | 명확화 질문을 반환할 때의 `status` 값은? | `ANSWERED`, `NO_EVIDENCE`, `CONFLICT`만 나온다 | [backend/01-api-contract](../backend/01-api-contract.md), [ai/rag/01-query](../ai/rag/01-query.md) |
| Q-22 | 다른 웹사이트가 관리자 브라우저를 통해 보내는 요청(CSRF)을 어떻게 막는가? | 본문 없는 POST와 multipart POST는 다른 사이트가 보낼 수 있고 네트워크 제한(D-03)으로는 막지 못한다. 로그인 도입과 함께 정한다 | [quality/01-security](../quality/01-security.md) |
| Q-16 | 문맥 확장 청크는 ES와 PostgreSQL 중 어디에서 조회하는가? | "제한 조회", "ID 직접 get 우회 금지"만 있다 | [backend/01-api-contract](../backend/01-api-contract.md), [ai/rag/01-query](../ai/rag/01-query.md) |

## 3. 수치

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-14 | 질문 응답의 history 길이, queue 크기, timeout은? | 존재만 정해졌고 값이 없다. 색인 Job의 값은 D-27로 정했다 | [backend/01-api-contract](../backend/01-api-contract.md), [infra/server/01-capacity](../infra/server/01-capacity.md) |
| Q-17 | "근거 부족" 판정 기준은? | `isInsufficient()`의 기준이 없다. RRF 점수는 순위 기반이라 관련도의 절대값을 나타내지 않는다 | [ai/rag/01-query](../ai/rag/01-query.md) |
