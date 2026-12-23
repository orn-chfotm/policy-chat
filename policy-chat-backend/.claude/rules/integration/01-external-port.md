---
paths:
  - "src/main/java/**/{ai,search,indexing,parsing,chat}/**/*.java"
  - "src/main/resources/application*.yml"
---

# 외부 연동 (Ollama, Elasticsearch)과 Worker

> 업무 규칙: [모델](../../../../docs/project/ai/ollama/01-models.md) · [질문 응답](../../../../docs/project/ai/rag/01-query.md) · [색인](../../../../docs/project/backend/03-indexing-and-publication.md)

## 핵심 규칙
1. 외부 호출은 port interface 뒤에 둔다. 서비스는 Spring AI와 Elastic Java Client의 타입을 모른다.
2. 임베딩과 답변 생성의 endpoint·모델은 따로 설정한다. 로컬은 같은 주소, 운영은 다른 컨테이너다.
3. 외부 호출을 DB 트랜잭션 안에서 하지 않는다.
4. 요청·응답 본문을 로그에 남기지 않는다.

| port | 위치 | 구현 |
|---|---|---|
| `EmbeddingPort` | `ai/port` | Ollama `/api/embed` |
| `ChatPort` | `ai/port` | Ollama `/api/chat`, `think:false` |
| `SearchPort` | `search/port` | Elastic Java Client. 색인, 검증 조회, BM25, kNN |

## 1. 설정

Spring AI의 자동 설정 하나로 두 endpoint를 표현하기 어려우므로 Bean을 직접 등록한다. 속성 이름은 예시다.

```yaml
# application-local.yml (backend를 컨테이너로 실행할 때)
easy-policy:
  ai:
    embedding:
      base-url: http://host.docker.internal:11434
      model: bge-m3
    chat:
      base-url: http://host.docker.internal:11434
      model: qwen3.5:4b
```

운영은 `http://ollama-embedding:11434`와 `http://ollama-llm:11434`, `qwen3.5:9b`를 쓴다.

## 2. 응답 검증
- 임베딩은 1024차원인지 확인한다.
- ES Bulk는 HTTP 200이어도 item별 오류를 확인한다.
- 모델 출력의 출처 ID는 전달한 근거 목록에 있는 것만 인정한다.

## 3. Worker 트랜잭션

```text
[TX] claim (lease, fence)  →  임베딩·Bulk·검증 (TX 없음)  →  [TX] 발행 전환
```

- claim과 발행 전환은 짧은 트랜잭션으로 나눈다. 그 사이의 외부 호출 동안 DB 커넥션을 잡지 않는다.
- 발행 전환에서 소유자와 fence를 다시 확인한다. 다르면 아무것도 바꾸지 않는다.
- 실패하면 Job에 `FAILED`와 원인을 기록한다. 원인에 규정 본문을 넣지 않는다.
