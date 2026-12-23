# 버전 정책과 검색 엔진 선정

> 근거: 기술서 v6.0 §02, §04

서비스별 기술은 [architecture/01-system](01-system.md) 2절에 있다.

## 1. 버전 정책

- Spring Boot 3.5.x의 OSS 지원이 종료(2026.06)되어 **Boot 4.2.x + Spring AI 2.1.x의 호환 GA 릴리스를 우선 검증**한다. Java 21은 Temurin을 쓴다.
- ES와 Elastic Java Client는 호환 버전으로, Nori 플러그인은 ES와 같은 버전으로 맞춘다.
- 이미지 digest, 모델 tag/digest, tokenizer, parser, prompt 버전을 고정하고 오프라인으로 반입한다.
- 시작 버전은 cashnest에서 함께 동작한 조합을 쓴다: [policy-chat-backend](../../../policy-chat-backend/.claude/rules/01-stack-and-structure.md), [policy-chat-admin-frontend](../../../policy-chat-admin-frontend/.claude/rules/01-stack-and-structure.md). Elasticsearch는 9.5.6이다. PDF 추출은 PDFBox 2.0.37과 Tabula-java 1.0.5를 쓴다. Tabula가 PDFBox 2.x에 의존해 3.x로 올릴 수 없다. FE의 남은 버전은 미정이다([overview/02-open-questions](../overview/02-open-questions.md) Q-05).

## 2. 검색 엔진 선정

| 비교 | Elasticsearch Basic | OpenSearch | Qdrant | pgvector |
|---|---|---|---|---|
| 라이선스 | ELv2 / Basic | Apache 2.0 | Apache 2.0 | PostgreSQL |
| 검색 | BM25·Nori·kNN | BM25·Nori·kNN | Dense/sparse/BM25 | SQL 벡터·FTS |
| 내장 RRF | 유료. Java로 대체 | 무료 검색 파이프라인 | 무료 Query API | 직접 구현 |
| 최신본 필터 | postId·시행일 | 동일 설계 가능 | payload/filter | JOIN/filter |
| 문서 보안 | 앱 ACL로 구현 | DLS/FLS 지원 | 앱 ACL 설계 | RLS 활용 가능 |
| 원자 발행 | RDB 포인터 별도 | RDB 포인터 별도 | RDB 포인터 별도 | 동일 DB TX 가능 |
| 판단 | **채택** | 고급 내장 기능이 필요할 때 | 벡터 중심 확대 시 | 운영 단순화·소규모 대안 |

- 채택 이유: 한국어 규정명·숫자·조항 번호·정확한 문구는 키워드 검색이 중요하고, ES는 Nori 분석과 벡터를 한 인덱스에서 관리한다. ES가 전용 Vector DB보다 항상 빠르다는 뜻은 아니다.
- 실제 같은 규정 코퍼스로 Recall@k, p95 검색 시간, 색인 시간, RAM·디스크를 비교한다.
- 전환 조건: Apache 2.0 검색 엔진이나 내장 RRF/DLS/FLS가 필수가 되면 OpenSearch를 먼저 검토한다. 이때 API·클라이언트·플러그인·색인 호환을 다시 검증한다.
