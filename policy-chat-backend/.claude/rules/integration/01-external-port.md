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
# application.yml: 임베딩 모델은 모든 환경에서 같다
easy-policy:
  ai:
    embedding:
      model: bge-m3
      digest: 7907646426070047a77226ac3e684fbbe8410524f7b4a74d02837e43f2146bab

# application-local.yml: 기본값은 PC에서 직접 실행할 때 쓰고, Compose는 환경 변수로 넣는다
easy-policy:
  ai:
    embedding:
      base-url: ${OLLAMA_EMBEDDING_URL:http://localhost:11434}

# application-prod.yml: 기본값을 두지 않는다
easy-policy:
  ai:
    embedding:
      base-url: ${OLLAMA_EMBEDDING_URL}
```

환경별 주소는 [Docker 배포](../../../../docs/project/infra/docker/01-deployment.md) 3절에 있다. 답변 생성 설정(로컬 `qwen3.5:4b`, 운영 `http://ollama-llm:11434`와 `qwen3.5:9b`)은 질문 응답을 만들 때 추가한다.

## 2. 응답 검증
- 임베딩 요청 값, 입력 한도, 한도 초과와 일시 오류의 구별은 [모델](../../../../docs/project/ai/ollama/01-models.md) 3절을 따른다. 한도 초과는 재시도하지 않는다.
- 임베딩은 1024차원인지 확인한다.
- ES Bulk는 HTTP 200이어도 item별 오류를 확인한다.
- 모델 출력의 출처 ID는 전달한 근거 목록에 있는 것만 인정한다.

## 3. Worker 트랜잭션

```text
[TX] claim (lease, fence)  →  임베딩·Bulk·검증 (TX 없음)  →  [TX] 발행 전환
```

- claim과 발행 전환은 짧은 트랜잭션으로 나눈다. 그 사이의 외부 호출 동안 DB 커넥션을 잡지 않는다.
- 진행률 저장, heartbeat, 발행 전환, 실패 기록은 모두 소유자와 fence를 다시 확인한다. 다르면 아무것도 바꾸지 않고 작업을 그만둔다.
- heartbeat는 임베딩 호출과 다른 스레드에서 보낸다. 임베딩 호출이 lease보다 길 수 있다.
- 파싱, 색인, heartbeat가 서로를 막지 않게 `spring.task.scheduling.pool.size: 3`으로 둔다. Spring Boot의 기본값은 1이다.
- 실패하면 Job에 `FAILED`와 원인을 기록한다. 원인에 규정 본문을 넣지 않는다.
