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
| Q-16 | 문맥 확장 청크는 ES와 PostgreSQL 중 어디에서 조회하는가? | "제한 조회", "ID 직접 get 우회 금지"만 있다 | [backend/01-api-contract](../backend/01-api-contract.md), [ai/rag/01-query](../ai/rag/01-query.md) |
| Q-20 | ES에는 발행 중인 글의 청크만 두는가, 과거 글의 청크도 두고 `active_post_id`로 거르는가? | D-13은 ES에 올라간 청크를 기준으로 답한다고 정했다. 기존 설계는 발행 전환 중 두 글이 함께 있을 수 있어 `active_post_id` 필터로 거른다. ES 연결 전에 정한다 | [ai/rag/01-query](../ai/rag/01-query.md), [backend/03-indexing-and-publication](../backend/03-indexing-and-publication.md) |

## 3. 수치

| ID | 질문 | 배경 | 반영 문서 |
|---|---|---|---|
| Q-13 | 청크 토큰 수를 세는 tokenizer는? | 초안 청킹은 토큰을 세지 않는다(D-16). 색인할 때 임베딩 입력 길이를 확인하려면 필요하다 | [backend/02-post-and-chunking](../backend/02-post-and-chunking.md) |
| Q-14 | lease 시간, heartbeat 주기, 재시도 횟수, history 길이, queue 크기, timeout은? | 존재만 정해졌고 값이 없다 | [backend/01-api-contract](../backend/01-api-contract.md), [backend/03-indexing-and-publication](../backend/03-indexing-and-publication.md), [infra/server/01-capacity](../infra/server/01-capacity.md) |
| Q-17 | "근거 부족" 판정 기준은? | `isInsufficient()`의 기준이 없다. RRF 점수는 순위 기반이라 관련도의 절대값을 나타내지 않는다 | [ai/rag/01-query](../ai/rag/01-query.md) |
