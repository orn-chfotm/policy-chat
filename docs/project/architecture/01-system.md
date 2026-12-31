# 시스템 아키텍처

> 근거: 기술서 v6.0 §03, §04, §07, §11, §15, §19 · 변경: [overview/03-decisions](../overview/03-decisions.md) D-02, D-03, D-06, D-07

## 1. 구성도

운영은 물리 서버 1대(Ubuntu Linux, Docker Engine / Compose)이며, 컨테이너별로 네트워크·리소스·데이터 볼륨을 분리한다.

```text
관리자                                  채팅 사용자 (테스트용 별도 사이트)
  │ 네트워크 단 접근 제한                  │
  ▼                                       ▼
policy-chat-admin-frontend              policy-chat-user-frontend
(Next.js / Node)                        (React + Vite 정적 파일)
  │ rewrites /api                         │ /api/chat/** (질문만 CORS 허용)
  └──────────────┬────────────────────────┘
                 ▼
policy-chat-backend (Java 단일 프로젝트, DDD 도메인 패키지)
  ├──→ PostgreSQL / 원본 파일 볼륨        (5432)
  ├──→ Elasticsearch Basic                (9200)
  └──→ Ollama                             (11434, /api/embed · /api/chat)
         로컬: 개발 PC에 설치된 Ollama 하나
         운영: ollama-embedding / ollama-llm 컨테이너

공통 운영: nginx(443, TLS) · Actuator + Prometheus / Grafana OSS
```

## 2. 서비스별 책임

| 서비스 | 기술 | 책임 |
|---|---|---|
| policy-chat-admin-frontend (관리자) | Next.js, React, TypeScript, TanStack Query, dnd-kit, PDF.js | 게시판·게시글·청크 편집, 원본 대조, 승인·발행, 진행률 |
| policy-chat-user-frontend (테스트용 채팅) | React, TypeScript, Vite | 질문 API 호출, 답변·출처 표시. 별도 사이트로 배포 |
| policy-chat-backend — 업무 영역 | Temurin 21, Spring Boot 4.2.x, JPA/JDBC, Flyway OSS | 파일, 게시판, 게시글, 청크, 승인/발행, 권한, 작업 DB |
| policy-chat-backend — AI 영역 | Spring AI 2.1.x(후보), Elastic Java Client | `EmbeddingPort`, `SearchPort`, `ContextBuilder`, `ChatPort`, `CitationValidator`, `IndexWorker` |
| postgres | PostgreSQL Community | 원본 metadata, 청크 트리, 게시글, Job, ACL, `active_post_id` |
| elasticsearch | Self-managed ES Basic, Nori plugin | dense_vector + BM25/kNN, postId별 파생 색인 |
| ollama-embedding | Ollama + BGE-M3 | 본문/질문 벡터 변환 |
| ollama-llm | Ollama + Qwen | 자연어 답변(non-thinking). 환경별 모델은 [ai/ollama/01-models](../ai/ollama/01-models.md) |
| 인프라 | Ubuntu, Nginx OSS, Docker Engine/Compose, Actuator, Prometheus/Grafana OSS | TLS, 볼륨, GPU 선택, 백업·메트릭 |

기술서는 업무 Java와 AI Java를 별도 프로젝트·컨테이너로 나누지만, 이 프로젝트는 **나누지 않는다.** 하나의 프로젝트 안에서 DDD 형태로 영역을 구분한다. 도메인·패키지 구성은 [backend 구조 문서](../../../policy-chat-backend/.claude/rules/01-stack-and-structure.md)에 있다.

## 3. 경계 규칙

1. **업무 DB는 업무 영역만 쓴다.** AI 영역은 승인된 글의 불변 청크와 활성 검색 범위를 업무 영역을 통해 받는다. 같은 프로세스 안의 호출이며 HTTP 내부 API를 두지 않는다.
2. **발행 포인터는 업무 영역만 바꾼다.** Worker는 색인·검증 결과를 넘기고, `active_post_id` 전환은 업무 영역의 단일 DB 트랜잭션이 한다.
3. **외부에는 Nginx만 노출한다.** 브라우저에서 ES·PostgreSQL·Ollama에 직접 접근할 수 없다.
4. **Spring AI는 Ollama 호출 어댑터로만 쓴다.** 저장소 자동화에 의존하지 않고, ES 검색·필터·RRF는 Java 명시 계약으로 구현한다.
5. **Kafka/Redis를 쓰지 않는다.** 비동기 작업은 DB Job + bounded worker pool로 처리한다.
6. **PostgreSQL이 원본이고 ES는 파생 색인이다.** ES에 두 글이 일시적으로 함께 있어도 검색 필터는 항상 RDB의 `active_post_id`만 허용한다.
7. **Qwen에는 벡터를 전달하지 않는다.** 질문과 검색된 규정의 텍스트·출처 메타데이터만 전달한다. 질의 벡터는 ES 검색에만 쓴다.
8. **ES Basic의 인덱스 권한은 앱의 문서 수준 ACL을 대체하지 않는다.** 현재는 사용자 식별이 없어 앱 ACL도 적용하지 않는다. 도입할 때 Spring Security + RDB ACL + ES query filter로 구현한다.

## 4. 단일 장애점

물리 서버가 장애 나면 전체 서비스가 중단된다. PostgreSQL·원본 파일·ES snapshot을 별도 백업 저장소에 두고 복원 시험을 한다.
