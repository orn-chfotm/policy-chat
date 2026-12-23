# 사내 규정 AI 챗봇 일반 RAG 개발 기술서 v6.0

TECHNICAL SPECIFICATION / ON-PREMISE RAG

게시판별 최종 발행 게시글 · 계층 청크 · 전체 색인

Java / React / PostgreSQL / Elasticsearch Basic / Ollama

> **문서 변환 안내:** 원본 PDF 32페이지(2026.12.22, 착수 검토용)의 전체 내용을 UTF-8 Markdown으로 변환했다. 표는 Markdown 표, 도식은 텍스트 트리·순차 목록, 차트는 수치 표로 표현했다. 원본의 기술 판단, 모델, 사양, 일정 및 예시를 유지했으며 이후 대화의 변경 사항을 추가하지 않았다. 코드 예시는 원본과 동일하게 개념 또는 발췌 예시이며 그대로 실행 가능한 완성 파일이 아니다.

## 표지 및 설계 기준 (원본 PDF p.01)

| 항목 | 설계 기준 |
| --- | --- |
| 버전 | v6.0 \| 2026년 12월 22일 \| 게시글 단위 발행·1개월 MVP 기준 |
| 목표 | 100~300명 이용. 복지규정·보안규정 등 게시판별 최종 발행 게시글만 검색하여 한국어로 근거 기반 답변. |
| 문서 관리 | 게시글 독립 저장, PDF/직접 기입, 전체 복제 후 수정, 카테고리별 계층 편집. 청크 버전·리비전 관리 없음. |
| 검색·AI | ES Basic + Nori + BM25/kNN + Java RRF. BGE-M3는 검색 대상 청크 임베딩, Qwen3.5 9B는 답변 생성. |
| 배포 | 단일 Ubuntu 물리 서버에 Docker Compose. Temurin 21 및 Spring·React 무료 OSS. GPU 48GB 시작 후보. |
| 일정 | 4주 / 실근무일 20일, Backend 1명 + Frontend 1명 가정. PDF·직접 작성 중심 시범 운영, 추가 형식·고급 기능 후속. |

**최종 결정:** 한 게시판의 모든 규정 카테고리를 통합한 게시글을 발행한다. 변경 시 새 게시글 전체를 복제한다. 신규 글 색인이 검증된 뒤 active_post_id만 전환하며, 기존 글은 PostgreSQL에 보존한다.

읽는 순서: 02~08 기술·환경 / 09~16 게시판·청크·발행 / 17~24 검색·응답·API / 25~32 배포·운영·일정·근거

## 목차
- 01. 최종 기술 결정 및 변경 이력 (원본 PDF p.02)
- 02. 무료 검색 엔진 선정 근거 (원본 PDF p.03)
- 03. 단일 온프레미스 서버 구성도 (원본 PDF p.04)
- 04. 서비스·기술 스택 및 책임 (원본 PDF p.05)
- 05. 무료 라이브러리 검토 - 앱·문서 (원본 PDF p.06)
- 06. 무료 라이선스 검토 - AI·인프라·QA (원본 PDF p.07)
- 07. Ollama 엔진과 모델 역할 구분 (원본 PDF p.08)
- 08. 게시판·통합 게시글·카테고리 구조 (원본 PDF p.09)
- 09. 게시글 작성·복제·계층형 청킹 (원본 PDF p.10)
- 10. BGE-M3 벡터 변환 대상과 재색인 범위 (원본 PDF p.11)
- 11. PostgreSQL 단순화 데이터 모델 (원본 PDF p.12)
- 12. Elasticsearch 저장 구조 (원본 PDF p.13)
- 13. 최종 게시글 전체 색인 프로세스 (원본 PDF p.14)
- 14. 무중단에 가까운 발행 전환 및 실패 복구 (원본 PDF p.15)
- 15. 비동기 색인 Job 및 게시글 상태 (원본 PDF p.16)
- 16. 일반 RAG - 질문 응답 프로세스 (원본 PDF p.17)
- 17. Hybrid Search 및 최종 발행 게시글 필터 (원본 PDF p.18)
- 18. Elasticsearch Basic 검색 기능표 (원본 PDF p.19)
- 19. 무료 Hybrid Search 구현 세부 (원본 PDF p.20)
- 20. 계층 청크와 컨텍스트 구성 (원본 PDF p.21)
- 21. 로컬 모델 호출 및 프롬프트 계약 (원본 PDF p.22)
- 22. REST API 및 서비스 간 계약 (원본 PDF p.23)
- 23. 답변 반환·React 위젯 · Java 구현 (원본 PDF p.24)
- 24. Docker 배포 및 Ollama 분리 예시 (원본 PDF p.25)
- 25. 단일 물리 서버 권장 사양 (원본 PDF p.26)
- 26. 컨테이너별 자원 예산과 통합 서버 운영 (원본 PDF p.27)
- 27. 100~300명 처리량 산정 및 부하 시나리오 (원본 PDF p.28)
- 28. 보안·운영 · 수용 테스트 (원본 PDF p.29)
- 29. 4주 개발 일정 및 MVP 범위 (원본 PDF p.30)
- 30. 공식 근거 자료 - 검색·AI·배포 (원본 PDF p.31)
- 31. 공식 근거 자료 - 라이선스·지원 (원본 PDF p.32)

---

## 01. 최종 기술 결정 및 변경 이력 (원본 PDF p.02)

**01  DECISIONS**

v5.0의 복잡한 청크 버전·리비전 관리를 독립 게시글 발행 방식으로 단순화했다.

| 항목 | 최종 결정 | 이유 |
| --- | --- | --- |
| 게시판 | 복지규정 / 보안규정 등 | 각 게시판은 여러 규정 카테고리 및 글의 집합. 검색 대상은 게시판별 최종 발행 게시글 1개. |
| 게시글 | 독립된 통합 규정 집합 | 등록·직접 작성·원본 업로드·전체 복제 지원. source_post_id는 연관 정보로만 사용. |
| 청크 | 카테고리 트리 + 실제 본문 | parent_id 및 sort_order. 개별 청크 버전·변경 추적·델타 불필요. |
| 색인 | 발행 대상 전체 검색 청크 색인 | 초기 전체 재임베딩. 새 글 검증 이후 active_post_id 전환. 다른 게시판 색인 유지. |
| 검색 엔진 | ES Basic + Java RRF | 한국어 Nori/BM25/kNN/필터. 전용 Vector DB 추가 불필요. |
| 로컬 AI | Ollama 2개 컨테이너 | BGE-M3 임베딩, Qwen3.5:9b 답변 생성. 재학습 없음. |
| 운영 | 단일 물리 서버, OSS/Basic | Docker 논리 분리. GPU 48GB 1장 시작 후보 및 부하 검증. |
| 일정 | 4주 MVP | PDF·직접 작성·게시글 복제·승인/발행·RAG·보안·시범 운영 우선. |

### 제거하는 구조

- chunk_versions, document_revisions, revision_chunk_items, index_generations, base_revision, 변경점 비교 및 개별 청크 델타 임베딩을 제거한다.

- 사용자에게 버전 번호를 매기거나 과거 청크를 복원하지 않는다. 과거 글 전체를 복제하여 새로운 글로 다시 승인·발행한다.

**가정:** 게시판은 복지규정·보안규정 등 규정 묶음이고 권한 단위도 기본 게시판으로 한다. 제한 문서가 섞이면 별도 게시판 또는 명시 문서 ACL을 적용하기 전 발행하지 않는다.

---

## 02. 무료 검색 엔진 선정 근거 (원본 PDF p.03)

**02  SEARCH ENGINE**

ES가 전용 Vector DB보다 항상 빠르다는 의미가 아니다. 기능과 운영 조건을 비교한다.

| 비교 | Elasticsearch Basic | OpenSearch | Qdrant | pgvector |
| --- | --- | --- | --- | --- |
| 라이선스 | ELv2 / Basic | Apache 2.0 | Apache 2.0 | PostgreSQL |
| 검색 | BM25·Nori·kNN | BM25·Nori·kNN | Dense/sparse/BM25 | SQL 벡터·FTS |
| 내장 RRF | 유료. Java 대체 | 무료 검색 파이프라인 | 무료 Query API | 직접 구현 |
| 최신본 필터 | postId·시행일 | 동일 설계 가능 | payload/filter | JOIN/filter |
| 문서 보안 | 앱 ACL로 구현 | DLS/FLS 지원 | 앱 ACL 설계 | RLS 활용 가능 |
| 원자 발행 | RDB 포인터 별도 | RDB 포인터 별도 | RDB 포인터 별도 | 동일 DB TX 가능 |
| 도입 판단 | 추천: 현재 설계 유지 | 고급 내장 기능이 필요할 때 | 벡터 중심 확대 시 | 운영 단순화·소규모 대안 |

### 선정 이유

- 한국어 규정명, 숫자, 조항 번호, 정확한 문구는 키워드 검색이 중요하며 의미 검색과 결합한다. ES는 Nori 분석과 벡터를 한 인덱스에서 관리한다. [1,2]

- RDB는 과거 게시글 원본을 보존하고 ES는 게시판별 active_post_id만 필터링한다. 단일 물리 서버에서 별도 Vector DB까지 함께 띄우지 않는다.

- 실제 동일 규정 코퍼스로 Recall@k, p95 검색 시간, 색인 시간, RAM·디스크를 비교한다. 검색 품질과 관리 용이성이 선택 기준이다.

**대안 전환 조건:** 무료 사용이 아닌 Apache 2.0 기반 검색 엔진 또는 내장 RRF/DLS/FLS 자체가 필수라면 OpenSearch를 먼저 검토한다. API/클라이언트/플러그인·색인 호환 재검증 필요. [3,11]

---

## 03. 단일 온프레미스 서버 구성도 (원본 PDF p.04)

**03  TOPOLOGY**

물리 서버 1대, Docker 컨테이너별 네트워크·리소스·데이터 볼륨 분리.

### 물리 서버 및 서비스 연결 (원본 구성도의 텍스트 표현)

```text
사내망 사용자 / 관리자 / 포털
  HTTPS 443 · 내부 SSO · 인증된 사용자
  ↓
단일 HOST / Ubuntu Linux · Docker Engine / Compose
  nginx / React
    443만 사내망 공개 · API Gateway
    ↓
  management-api (Java)
    파일 · 게시판 · 청크 · 승인 · 권한 · Job API
    ├──→ PostgreSQL / 원본 볼륨
    │      5432 내부 전용
    └──→ ai-orchestrator (Java / Spring AI)
           관리 API / 내부 인증
           색인 Worker · Hybrid Search · RRF · 문맥 구성 · ChatClient
           ├──→ Elasticsearch Basic
           │      9200 / TLS · Nori·BM25·kNN
           │      ES 색인·검색 / TLS
           ├──→ ollama-embedding
           │      Ollama + BGE-M3 / CPU 우선
           │      11434 /api/embed
           └──→ ollama-llm
                  Ollama + Qwen 9B / GPU 우선
                  11434 /api/chat
공통 운영: Actuator + Prometheus / Grafana OSS · 모델/PG/ES 독립 볼륨 · 내부망
```

외부에는 Nginx만 노출한다. AI 서비스는 관리 API를 통해 승인 게시글·ACL·active_post_id 정보를 읽고 ES 검색·색인을 수행한다. Ollama 컨테이너는 포트가 같아도 내부 DNS 이름이 다르다.

**단일 장애점:** 물리 서버 장애 시 전체 서비스가 중단된다. PG·원본·ES snapshot은 별도 백업 저장소로 보호하고 복원 시험을 실시한다.

---

## 04. 서비스·기술 스택 및 책임 (원본 PDF p.05)

**04  STACK**

업무 Java와 AI Java를 프로젝트/컨테이너로 분리하되 같은 물리 호스트와 Git 저장소를 사용한다.

| 서비스 | 기술 | 책임 |
| --- | --- | --- |
| admin-web / widget | React, TypeScript, Vite, TanStack Query, dnd-kit, PDF.js | 관리자 SPA, 원본 검수, 포털 위젯, polling + SSE. |
| management-api | Temurin 21, Spring Boot 4.2.x, Security, JPA/JDBC, Flyway OSS | 파일, 게시판, 독립 게시글, 청크, 승인/발행, 권한, 작업 DB. |
| ai-orchestrator | Temurin 21, Boot 4.2.x, Spring AI 2.1.x 후보, Elastic Java Client | EmbeddingPort, SearchPort, ContextBuilder, ChatPort, CitationValidator, IndexWorker. |
| postgres | PostgreSQL Community | 원본 metadata, 청크 트리, 게시글 복제, Job, ACL, active_post_id. |
| elasticsearch | Self-managed ES Basic, Nori plugin | dense_vector + BM25/kNN, postId별 파생 색인. |
| ollama-embedding | Ollama MIT + BGE-M3 MIT | 본문/질문 벡터 변환. /api/embed. |
| ollama-llm | Ollama MIT + Qwen3.5 9B Apache 2.0 | 자연어 답변. /api/chat, non-thinking 모드. |
| 인프라 | Ubuntu, Nginx OSS, Docker Engine/Compose, Actuator, Prometheus/Grafana OSS | GPU 선택, TLS, 볼륨, 백업·메트릭. |

### 버전 및 배포 정책

- Boot 3.5.x의 OSS 지원 종료(2026.06)로 Boot 4.2.x + Spring AI 2.1.x 호환 GA 릴리스를 우선 검증. Java 21은 Temurin. [4,12,13]

- ES와 Elastic Java Client 호환 버전, Nori 버전 일치. 이미지 digest, 모델 tag/digest, tokenizer, parser 및 prompt 버전 고정. 오프라인 반입.

**기능 경계:** Spring AI는 Ollama 호출 어댑터로 쓰되 복잡한 저장소 자동화에 의존하지 않는다. ES 검색·필터·RRF는 Java 명시 계약으로 구현한다.

---

## 05. 무료 라이브러리 검토 - 앱·문서 (원본 PDF p.06)

**05  LICENSE**

필수 직접 의존성의 라이선스 기준. 정확한 Maven/npm lock 및 하위 의존성은 구현 후 감사한다.

| 구분 / 라이브러리 | 라이선스 | 선정 조건 |
| --- | --- | --- |
| Eclipse Temurin OpenJDK 21 | GPLv2 + Classpath Exception | Oracle JDK 21 대신 Temurin. [12] |
| Spring Boot / Security / Data / AI | Apache 2.0 | 호환 GA 및 무료 OSS 보안 업데이트 가능한 버전. [4,13] |
| Hibernate ORM | LGPL 2.1 또는 Apache 2.0 (버전별) | 선택한 버전의 LICENSE/NOTICE 확인. |
| Elastic Java Client | Apache 2.0 | ES 서버와 호환되는 공식 클라이언트. |
| PostgreSQL JDBC | BSD 계열 | 공식 JDBC 드라이버. |
| Flyway OSS | Apache 2.0 | org.flywaydb OSS core + PostgreSQL 모듈; 기본 SQL migrate. 상용 CLI/Enterprise 제외. [14] |
| React / Vite / TanStack Query / dnd-kit | MIT | 공식 OSS 패키지. 유료 UI 컴포넌트 불필요. |
| TypeScript / PDF.js | Apache 2.0 | 원본 검수 화면 및 JS 빌드. |
| PDFBox / hwplib / Tesseract | Apache 2.0 | 공식 라이브러리 및 kor/eng OCR 데이터. |
| Tabula-java | MIT | 표 추출. PDFBox 의존성 버전 충돌/표 품질 테스트. |
| HWPX ZIP / StAX, 자체 청킹 | OpenJDK / 자체 코드 | 상용 한컴 SDK나 PDF 변환 API 불필요. |

**무료의 정의:** 회사 내부 운영에 라이선스 구독료가 필요 없는 소프트웨어를 선택한다. 무료와 모든 코드가 동일한 오픈소스 라이선스라는 의미는 다르다. LGPL/AGPL/GPL 및 제3자 저작권 고지 등 사용 조건은 준수한다.

---

## 06. 무료 라이선스 검토 - AI·인프라·QA (원본 PDF p.07)

**06  LICENSE**

무료 로컬 실행에 한정한다. 클라우드·상용 지원·구독 플랜은 사용하지 않는다.

| 구분 / 소프트웨어 | 라이선스 / 판정 | 선정 조건 |
| --- | --- | --- |
| Elasticsearch / Nori | ELv2 기본 배포 + Basic | 내부 무료 운영, Trial 금지. 기본 배포판은 Apache 2.0 제품으로 간주하지 않는다. [3] |
| Ollama | MIT | 로컬 API + OLLAMA_NO_CLOUD=1. [15] |
| BGE-M3 / Qwen3.5-9B | MIT / Apache 2.0 | 공식 모델 및 양자화 tag별 LICENSE 확인. [15] |
| Ubuntu / Docker Engine / Compose | OSS / 기본 무료 | Docker Desktop 미사용. Ubuntu Pro·유료 지원은 별도. [16] |
| PostgreSQL / Nginx OSS | PostgreSQL / BSD 계열 | 커뮤니티 배포판, Nginx Plus 제외. |
| Prometheus / Grafana OSS | Apache 2.0 / AGPLv3 | OSS 대시보드 및 기본 모니터링, Enterprise/Cloud 제외. [17] |
| JUnit / Spring Boot Test | EPL 2.0 계열 / Apache 2.0 | 공식 테스트 모듈. |
| Testcontainers / Playwright | MIT / Apache 2.0 | Linux Docker Engine 활용. Testcontainers Cloud 제외. |
| k6 OSS / Locust / vLLM 후보 | AGPLv3 / MIT / Apache 2.0 | 로컬 부하 시험 및 선택 추론 엔진. |

### 릴리스 체크

- SBOM(CycloneDX/SPDX): Maven, npm lock, OS/컨테이너 이미지, OCR/모델 weights, GPU 드라이버 및 toolkit까지 라이선스·취약점 검토. LICENSE/NOTICE 유지.

- CI는 승인된 artifact와 digest만 허용. ES GET /_license 결과 type=basic, status=active 확인. 유료 Trial 상태 테스트 금지.

**비용과 한계:** 필수 소프트웨어 구독료 0원 목표. 하드웨어·전력·운영비와 지원 계약은 별도. 실제 빌드/lock 파일을 확보하지 않은 설계 단계 감사로, 하위 의존성 전체 무료 인증은 아니다.

---

## 07. Ollama 엔진과 모델 역할 구분 (원본 PDF p.08)

**07  MODELS**

ollama-embedding과 ollama-llm은 모델 이름이 아니라 동일 Ollama 엔진을 실행하는 Docker 서비스 이름이다.

### Ollama 서비스 및 모델 연결 (원본 구성도의 텍스트 표현)

```text
하나의 물리 서버 / 동일 ollama/ollama 이미지·독립 컨테이너
├── ollama-embedding
│   Ollama runtime 인스턴스
│   내부 11434 / CPU 우선
│   ↓
│   모델: bge-m3
│   텍스트 → 1024차원 벡터 확인
│   POST /api/embed
└── ollama-llm
    Ollama runtime 인스턴스
    내부 11434 / GPU 우선
    ↓
    모델: qwen3.5:9b
    질문+근거 → 자연어 답변
    POST /api/chat
```

| 항목 | ollama-embedding | ollama-llm |
| --- | --- | --- |
| 모델 로드 | BGE-M3 | Qwen3.5 9B |
| HTTP 주소 | http://ollama-embedding:11434 | http://ollama-llm:11434 |
| 이용 시점 | 최종 승인 글 전체 검색 청크 색인 + 질문 1회 | 검색 원문 확보 후 답변 1회 |
| 자원 | CPU 우선, 별도 worker pool | GPU 우선, bounded queue |
| 저장 | 독립 embedding 모델 볼륨 | 독립 llm 모델 볼륨 |

### 컨테이너를 분리하는 이유

- Ollama 서버 하나에도 여러 모델을 로드할 수 있다. 분리하면 리소스 제한·병렬도·모델 캐시 및 장애 영향을 독립적으로 관리한다. 같은 11434라도 Docker DNS 이름이 달라 충돌하지 않는다.

- 관리 API/AI 서비스가 모델 이름과 endpoint를 명시한다. 컨테이너 명만 지정하여 모델이 자동 선택되는 것은 아니다. BGE-M3는 Qwen이 아니며 답변을 만들지 않는다.

**데이터 경계:** BGE-M3 질의 벡터는 ES로 전달한다. Qwen에게는 질문과 검색된 규정의 텍스트·출처 메타데이터만 전달한다. 모델 학습 및 외부 AI API 불필요.

---

## 08. 게시판·통합 게시글·카테고리 구조 (원본 PDF p.09)

**08  BOARD MODEL**

복지규정과 보안규정은 독립 게시판이며 각 게시판에서 발행된 게시글은 최대 1개다.

### 게시판 계층 (원본 구성도의 텍스트 표현)

```text
복지규정 게시판 (B01)
└── P003 / 최종 발행
    독립 게시글 전체 규정 묶음
    ├── 인사규정 (GROUP)
    │   채용 / 인사평가
    └── 휴가규정 (GROUP)
        공통 신청 절차 / 연차 / 경조사 / 병가

보안규정 게시판 (B02)
└── P008 / 최종 발행
    독립 게시글 전체 규정 묶음
    ├── 보안담당자 (GROUP)
    │   지정 / 역할 및 책임
    └── 보안사고 처리 (GROUP)
        신고 절차 / 대응 절차
```

| 계층 | 정의 / 구현 |
| --- | --- |
| board | 규정 유형·권한의 논리 단위. 예: 복지규정, 보안규정. active_post_id 0 또는 1개. |
| post | 해당 게시판의 전체 규정 묶음. 여러 PDF 업로드 및 직접 입력을 하나로 편집. 과거 글과 독립. |
| category / group | 게시글 내부 트리 노드. 예: 인사규정, 휴가규정, 보안담당자. 내용 없는 그룹은 검색 메타데이터만. |
| content chunk | 실제 규정 본문·조항·공통·예외·표. 상위 카테고리와 출처를 저장하여 검색·문맥 구성. |

**검색 범위:** 복지규정 개정 시 P004만 새로 색인하고 B01 포인터를 전환한다. 보안규정 P008은 그대로 유지한다. 질의에 따라 허용된 모든 활성 게시글을 한 번에 검색한다.

---

## 09. 게시글 작성·복제·계층형 청킹 (원본 PDF p.10)

**09  POST COPY**

게시글 간 변경점 비교는 하지 않는다. 복제는 편집 편의를 위한 새 글 생성 기능이다.

1. **작성/복제** — PDF·직접 입력
2. **청킹** — 조항·표·계층
3. **관리자 편집** — 검수·그룹화
4. **승인** — 내용 동결

| 단계 | 처리 규칙 |
| --- | --- |
| 신규 작성 | PDF 업로드(여러 파일 가능) 또는 직접 기입. 파일별 metadata, page, 원본 hash 저장. |
| 전체 복제 | source_post_id를 선택적으로 기록. 새 post_id와 모든 새 chunk_id 발급. 부모 ID·관계·출처 연결을 새 ID로 재매핑한다. |
| 파일 참조 | 원본 blob은 불변 storage_key로 공유 가능. 새 post_files 행과 연결. 다른 글의 원본/청크를 수정하거나 삭제하지 않는다. |
| 자동 청킹 | Java PDFBox / Tabula-java. 조·항·호·별표·표 보존. 300~800 토큰, 긴 조항 overlap 50~100 시작 후보. |
| 계층 편집 | GROUP / CONTENT / COMMON_RULE / EXCEPTION / TABLE. parent_id·sort_order, 순환/타 글 부모 금지. 필요 시 분할·병합. |
| 검수 및 승인 | PDF.js 원문·페이지·표 대조. Draft만 편집. 승인 시 내용 동결. 승인·발행 글 수정이 필요하면 새 글 전체 복제. |

### 1개월 범위

- PDF(텍스트 기반)와 직접 기입, 기본 계층 편집·복제·승인·출처 확인을 우선 구현한다.

- HWP/HWPX, 스캔 PDF OCR 및 고급 Drag & Drop은 자료 유형과 일정에 따라 후속 적용. 무료 파서 선택은 6~7쪽 기준 유지.

**독립성:** 복제 후 이전 글을 변경해도 새 글에 반영되지 않는다. 원본 공유는 파일 저장 용량 절약을 위한 불변 참조일 뿐, 게시글/청크 데이터 공유나 버전 관리가 아니다.

---

## 10. BGE-M3 벡터 변환 대상과 재색인 범위 (원본 PDF p.11)

**10  EMBEDDING**

검색할 실제 규정 본문만 임베딩한다. 부모 분류명 자체에 대한 별도 임베딩은 기본적으로 불필요하다.

| 청크 유형 | 임베딩 | 조건 |
| --- | --- | --- |
| 게시판 이름 / 게시글 제목 | 별도 안 함 | 메타데이터 또는 임베딩 입력의 문맥으로 포함. |
| GROUP (내용 없는 카테고리) | 아니요 | PostgreSQL 트리와 breadcrumb metadata로만 관리. |
| CONTENT / TABLE | 예 | 규정 원문·표 머리글·단위·출처 보존. |
| COMMON_RULE / EXCEPTION | 예 | 공통 절차 및 예외를 실제 검색 대상으로 색인. |
| 내용이 있는 부모 노드 | 예 | 자체 규정 본문이 있을 때만 검색 대상. |

### 임베딩 입력 예시 (가상의 규정)

```text
게시판: 복지규정
카테고리: 휴가규정 > 경조사 휴가
제목: 제12조 경조사 휴가
본문: 부모 사망 시 경조사 휴가 ...
```

### 전체 색인 vs 벡터 재사용

| 예: 검색 대상 100개 중 5개 수정 | MVP 전체 재임베딩 | 선택 최적화 |
| --- | --- | --- |
| BGE-M3 호출 대상 | 100개 | 5개 (나머지 95개 재사용 가능 조건) |
| ES 신규 게시글 색인 | 100개 모두 | 100개 모두 |
| 청크 버전 관리 | 없음 | 없음. 입력 hash + 모델 digest 캐시 |

**MVP 결정:** 발행할 게시글의 검색 가능한 청크를 모두 배치 임베딩하고 모두 색인한다. 다른 게시판은 변경하지 않는다. 재사용은 추후 병목 실측 시 정규화 입력+모델 digest+차원으로 캐시하며, 새 ID의 전체 글 색인은 생략하지 않는다.

- BGE 모델 profile은 전체 게시판에서 고정. 모델 교체 시 모든 활성 글을 별도 인덱스로 재임베딩·검증 후 검색 인덱스를 전환한다.

---

## 11. PostgreSQL 단순화 데이터 모델 (원본 PDF p.12)

**11  DATA MODEL**

관리 API만 업무 DB를 쓰며, AI 서비스는 승인된 게시글의 불변 청크와 활성 검색 범위를 API로 받는다.

| 테이블 | 핵심 컬럼 및 제약 |
| --- | --- |
| boards | board_id PK, name, active_post_id (nullable), status. 활성 글은 동일 board 소속 FK. |
| posts | post_id PK, board_id FK, source_post_id nullable, title, status, created_by/at, approved_by/at, published_at. |
| post_files | file_id PK, post_id FK, storage_key, original_name, mime, sha256, page_count. 복제 시 불변 blob 공유 가능. |
| post_chunks | chunk_id PK, post_id, parent_id nullable, sort_order, type, title, content, clause_no, effective_from/to. 트리 순환 방지. |
| post_chunk_sources | chunk_id, file_id nullable, page_start/end, bbox, source_kind(PDF/MANUAL). 같은 post만 참조. |
| chunk_relations (선택) | source_chunk_id, target_chunk_id, relation_type(COMMON/EXCEPTION/REFERENCE). 같은 post 내 관계. |
| parse_jobs | job_id, post_id, file_id, state, attempt, error. PDF 파싱 결과는 DRAFT에 반영. |
| indexing_jobs | job_id, board_id, post_id, idempotency_key, state, attempt, owner, lease_until, fence, model_profile, total/processed/error, requested_at. |
| board_permissions / audit_logs | board_id, subject, permission; 행위자/대상/시간/결과. 원문·질문 본문은 감사 로그에 저장하지 않음. |

### 필수 정합성

- board_id + post_id, post_id + chunk_id 관계 검증. 게시글과 청크의 소속 혼합 금지. active_post_id는 승인·색인 성공 글만 가능.

- 부분 UNIQUE 또는 이와 동등한 제약으로 게시판별 활성 Job 최대 1개 보장. 동일 글 중복 발행 요청은 idempotency key로 처리.

**버전 테이블 없음:** draft/approved/published/archived는 posts의 상태다. source_post_id로 복제 관계를 표현할 뿐 개별 청크 version, revision, delta, generation을 두지 않는다.

---

## 12. Elasticsearch 저장 구조 (원본 PDF p.13)

**12  ES INDEX**

공통 regulations-v1 인덱스에 검색 가능한 청크를 저장한다. 게시판마다 인덱스를 따로 만들 필요가 없다.

| ES 필드 | 타입 / 의미 |
| --- | --- |
| _id | postId:chunkId. 승인 이후 내용 불변; 재시도 동일 ID upsert. |
| boardId / postId / chunkId | keyword. 전역 고유 postId/청크 ID 및 게시판 소속. |
| parentId / categoryPath / type | keyword / text multi-field; 상위 경로·그룹·공통·예외 구분. |
| title / content / breadcrumbText | text, Nori. 절/조항명·본문·상위 분류 검색. |
| clauseNo / fileId / sourceAnchor | keyword / 출처 metadata. manual은 원본 페이지 대신 직접 입력 표시. |
| effectiveFrom / effectiveTo | date, 옵션. 종료일 exclusive, 미지정 허용. |
| embedding | dense_vector(1024), cosine. BGE-M3 API 실제 차원 및 고정 모델 profile 검증. |

### Mapping 핵심 예시 (필수 필드 발췌)

```http
PUT regulations-v1
{ "mappings": { "properties": {
    "boardId":{"type":"keyword"}, "postId":{"type":"keyword"},
    "chunkId":{"type":"keyword"}, "parentId":{"type":"keyword"},
    "clauseNo":{"type":"keyword"}, "title":{"type":"text","analyzer":"nori"},
    "content":{"type":"text","analyzer":"nori"},
    "breadcrumbText":{"type":"text","analyzer":"nori"},
    "effectiveFrom":{"type":"date"}, "effectiveTo":{"type":"date"},
    "embedding":{"type":"dense_vector","dims":1024,
      "index":true,"similarity":"cosine"}
} } }
```

Nori는 선택 ES 버전과 일치하는 플러그인 설치. 실제 migration에 categoryPath, sourceAnchor, 관계 metadata 및 indexing 설정을 추가한다. [1,2]

---

## 13. 최종 게시글 전체 색인 프로세스 (원본 PDF p.14)

**13  INDEXING**

Qwen은 색인 시 호출하지 않는다. 신규 게시글의 모든 검색 가능 청크를 BGE-M3로 배치 변환한다.

**참여 컴포넌트:** 관리자 / 관리 API / AI Worker / BGE-M3 / ES

1. 관리자 → 관리 API: 승인·발행 요청
2. 관리 API → 관리 API: 승인 글 동결/Job
3. 관리 API → 관리자: 202 + jobId
4. AI Worker → 관리 API: Job claim/lease
5. 관리 API → AI Worker: 승인 글 전체 청크
6. AI Worker → BGE-M3: 본문·경로 batch
7. BGE-M3 → AI Worker: 임베딩 배열
8. AI Worker → ES: postId 전체 Bulk
9. ES → AI Worker: item 결과/검색 검증
10. AI Worker → 관리 API: ready/fence/검증
11. 관리 API → 관리 API: active_post_id TX
12. 관리자 → 관리 API: 상태 polling
13. 관리 API → 관리자: SUCCESS / FAILED

Worker는 승인 글의 expected chunk count/ID 집합, 모델 profile, Bulk item 성공 결과, refresh 후 검색 가능 여부를 확인한다. 관리 API가 Job 소유권과 대상 게시판을 확인한 뒤 발행을 완료한다.

---

## 14. 무중단에 가까운 발행 전환 및 실패 복구 (원본 PDF p.15)

**14  PUBLICATION**

게시글 버전 관리는 없지만 PostgreSQL과 ES는 분산 저장소이므로 안전한 발행 전환은 필요하다.

1. **활성 P003** — 기존 규정 유지
2. **P004 준비** — 신규 전체 색인
3. **검증 완료** — 검색 가능 확인
4. **발행 TX** — active → P004

| 항목 | 정책 |
| --- | --- |
| 불변 대상 | 승인한 글은 편집 금지. 내용이 다르면 새 post_id로 복제·승인. Job은 고정된 BGE 모델 profile 사용. |
| 일괄 색인 | 모든 실제 본문 청크를 postId:chunkId로 upsert. Bulk HTTP 200만 확인하지 않고 item별 오류 검사. |
| 검증 | refresh 후 대상 postId의 expected ID·건수·대표 검색·벡터 차원 검사. 실패 시 발행 금지. |
| 포인터 전환 | 관리 API 단일 DB TX에서 board row lock, 대상 글 승인/소속·active job·lease/fence 확인. active_post_id 변경, 신규 PUBLISHED, 기존 ARCHIVED, Job SUCCESS를 함께 처리. |
| 실패/재시도 | 기존 active 유지. 수정 없는 동일 승인 글과 동일 모델로 멱등 재시도. 오래된 worker는 게시판 포인터/다른 글을 변경할 수 없음. |
| 정리/복원 | 전환 후 이전 글의 ES 문서는 해당 boardId+postId 조건 삭제(활성 포인터 재확인, 진행 요청 grace·이전 writer 종료 확인). 실패 시 정리 재시도. PG 원본 보존. 복원하려면 과거 글을 새 글로 복제·발행. |

**중요:** ES에 두 게시글이 일시 존재할 수 있지만 검색 필터는 항상 RDB active_post_id만 허용한다. 신규 색인 실패나 DB commit 실패 시 기존 글 검색이 유지된다. 다른 게시판에는 영향 없음.

---

## 15. 비동기 색인 Job 및 게시글 상태 (원본 PDF p.16)

**15  JOB & EDIT**

업무용 버전 이력 없이 PostgreSQL 작업 테이블로 발행 상태와 장애 복구를 관리한다.

1. **DRAFT** — 작성·복제·편집
2. **APPROVED** — 승인/동결
3. **PUBLISHED** — 색인 성공·활성
4. **ARCHIVED** — 과거 글 보존

| 영역 | 구현 명세 |
| --- | --- |
| 게시글 상태 | DRAFT만 수정 가능. 승인 글은 내용 동결. 게시판별 PUBLISHED 1개(또는 없음). 이전 글은 ARCHIVED. |
| Job 상태 | QUEUED → RUNNING → VERIFYING → SUCCESS 또는 FAILED. 승인 글에 연결. FAILED는 기존 PUBLISHED에 영향 없음. |
| 등록 | POST /posts/{id}/publish 승인·권한·게시판별 active job 검증. Job 생성은 DB TX. 동일 idempotency key 중복 금지. |
| Worker claim | 관리 API의 internal claim 호출. FOR UPDATE SKIP LOCKED 등의 짧은 TX. 소유권 lease/heartbeat 및 fence. |
| 복구 | 만료 작업 재획득. 오류 item 점검, 일시적 오류 제한 재시도. 오래된 worker는 ready 거부. 모델 profile 불일치 시 중지. |
| 편집 | 승인 전 동시 편집은 lock 또는 updated_at 조건으로 충돌 감지. 변경 이력/청크 버전 테이블은 없음. |
| 관리 UI | 작성/승인/발행/과거 상태, 진행률 total/processed, 단계·오류·재시도. 2.5초 polling은 시작점. |

**단순화:** Kafka/Redis 없이 DB Job + bounded worker pool. 본문 변경 시 기존 승인 글 재사용 금지, 새 post 생성. 색인 작업 상태와 게시글 이력은 서로 다른 개념이다.

---

## 16. 일반 RAG - 질문 응답 프로세스 (원본 PDF p.17)

**16  QUERY**

AI 서비스가 검색 순서를 제어한다. Qwen은 검색 판단용 선행 호출 없이 최종 답변 1회만 생성한다.

**참여 컴포넌트:** 사용자 / 관리 API / AI Service / BGE-M3 / ES / Qwen

1. 사용자 → 관리 API: 질문/인증
2. 관리 API → AI Service: 질문+인증 주체
3. AI Service → 관리 API: 검색 scope
4. 관리 API → AI Service: 활성 postId/ACL
5. AI Service → BGE-M3: 질문 임베딩
6. BGE-M3 → AI Service: 1024차원 벡터
7. AI Service → ES: BM25 + kNN/filter
8. ES → AI Service: 관련 원문/출처
9. AI Service → AI Service: RRF·문맥 조합
10. AI Service → Qwen: 질문 + 규정 원문
11. Qwen → AI Service: 최종 답변
12. AI Service → 관리 API: 검증 답변/근거
13. 관리 API → 사용자: 응답/출처

근거 부족하면 Qwen을 호출하지 않고 NO_EVIDENCE를 반환할 수 있다. 질문 벡터는 ES 검색에만 사용하며 Qwen에는 전달하지 않는다.

---

## 17. Hybrid Search 및 최종 발행 게시글 필터 (원본 PDF p.18)

**17  RETRIEVAL**

사용자에게 허용된 게시판의 현재 active_post_id만 검색한다. 질문마다 모델로 게시판을 먼저 분류할 필요는 없다.

| 단계 | 초기 구현 규칙 |
| --- | --- |
| 검색 범위 | 관리 API에서 로그인 주체의 board 권한 확인 및 globally unique active postId 목록 취득. 빈 범위면 검색하지 않고 유보. |
| Dense | BGE-M3 질문 embedding 1회, top k 20, num_candidates 100 가정. knn.filter에 active postId와 시행일 조건. [1] |
| Lexical | Nori multi_match(title^2, content, breadcrumbText), 정확 clauseNo 가중치. 같은 scope를 bool.filter 적용. |
| 결합 | Java RRF (rank score = sum(1/(60+rank))). postId:chunkId로 dedup. 상위 3~5개 후보 선택. |
| 문맥 확장 | 같은 활성 post의 부모/공통/예외/참조 청크만 제한 조회. 필요한 근거만 전달; 원문·권한·시행일 재확인. |

### kNN 요청 예시 (q는 실제 1024차원 벡터)

```http
POST regulations-v1/_search
{"size":20, "_source":["postId","chunkId","title","content","sourceAnchor"],
  "knn":{"field":"embedding","query_vector":<q>,"k":20,
    "num_candidates":100,"filter":{"bool":{"filter":[
      {"terms":{"postId":["P003","P008"]}},
      <effective-date-filter>
    ]}}}}
```

P003=복지규정, P008=보안규정의 가상 활성 글. 실제 ID 및 필터는 서버에서 생성. postId 전역 고유 및 소속 검증 전제. 문서 ACL이 필요하면 같은 필터에 허용 문서 조합을 추가한다.

시행일은 Asia/Seoul 기준 (시작일 ≤ 현재 또는 미지정) AND (종료일 > 현재 또는 미지정). MVP는 시행 시점에 수동 발행하며 자동 예약 발행은 제외.

**무료 운영:** BM25/kNN은 Basic 검색 API, 두 검색은 병렬/_msearch, 순위 결합은 Java 구현. 검색 시작 및 답변 전 최신 발행·권한 재확인.

---

## 18. Elasticsearch Basic 검색 기능표 (원본 PDF p.19)

**18  ES BASIC**

무료 Self-managed Basic에서 사용할 일반 검색 API. 실제 고정 버전으로 기능 시험한다. [1,2,3]

| 기능 | 판정 | 청크 검색 활용 |
| --- | --- | --- |
| dense_vector / HNSW kNN / cosine | Basic | BGE-M3 벡터 저장·의미 유사도 검색. |
| script_score / exact cosine | Basic | 소규모 후보 정밀 비교·ANN 기준 평가. 전체 대규모 스캔 주의. |
| Nori / BM25 / multi_match | Basic | 한국어 형태소·제목·본문·breadcrumb 검색. |
| match / match_phrase / fuzzy | Basic | 일반 문장, 정확 표현, 오타 대응(정확 번호에 fuzzy 금지). |
| term / terms / range / bool.filter | Basic | 조항 번호·문서/게시글 ID·시행일·ACL 범위 필터. |
| kNN filter (pre-filter) | Basic | 허용된 최신본 범위에서 top k 탐색. |
| 필드 boost / highlighting | Basic | 규정명·조항 번호 우대, 검색 근거 UI 강조. |
| 사용자 사전 / 동의어 분석 | Basic | 사내 약어·규정명, 고정 분석기 설정. 변경 시 버전 정책. |
| _msearch / _bulk / refresh | Basic | BM25+kNN 검색 일괄 호출, 대량 색인·검증. |
| Snapshot / 기본 TLS·RBAC | Basic | 기본 백업, 서비스 계정 및 인덱스 단위 권한. |
| 내장 RRF·Linear retriever | 유료 제외 | Java 알고리즘으로 구현. |
| DLS/FLS / ES 내장 SSO | 유료 제외 | Spring Security + RDB ACL + ES query filter. |
| ELSER / Elastic ML·Rerank | 사용 제외 | Ollama BGE-M3 및 Qwen. 필요 시 별도 무료 로컬 reranker 검토. |

**주의:** ES 전체 제품 기능이 무료라는 뜻이 아니다. semantic_text / Inference API / ML 모델 관리 등 버전·기능별 조건이 다른 기능은 필수 경로에서 제외한다. Basic 상태에서 수용 테스트를 통과해야 한다.

---

## 19. 무료 Hybrid Search 구현 세부 (원본 PDF p.20)

**19  RRF & ACL**

Java 순위 결합과 사용자 인증/권한 계산으로 유료 검색·보안 기능 의존을 제거한다.

1. **병렬 검색** — BM25 / kNN 각 20
2. **Java RRF** — 중복 제거/정렬
3. **문맥 구성** — top 3~5

### RRF 기본 로직 (의사코드)

```java
for (List<Hit> hits : List.of(lexicalHits, denseHits)) {
  for (int i = 0; i < hits.size(); i++) {
    Hit hit = hits.get(i);
    String key = hit.postId() + ":" + hit.chunkId();
    scores.merge(key, 1.0 / (60 + i + 1), Double::sum);
  }
}
// score 내림차순 + 동일 점수 안정적인 tie-break; top 3~5 선별
```

BM25 원점수와 벡터 유사도 원점수의 스케일 차이를 무시하고 순위로 결합한다. 검색 결과에 없는 항목은 해당 검색 점수 0. 두 검색은 병렬 또는 _msearch로 호출한다. [18]

### 동일 ACL 범위의 강제 적용

| 단계 | 필터 및 검증 |
| --- | --- |
| 관리 API | 인증 주체 기반 게시판 접근 권한과 active_post_id 계산. 클라이언트가 전달한 권한 목록은 신뢰하지 않음. |
| BM25 | bool.filter에 허용된 고유 active postId 및 effective 날짜 적용. 게시판 소속 확인. |
| kNN | 동일 postId 범위를 knn.filter에 넣어 pre-filter. 별도 문서 ACL이 있으면 동일 조건 추가. |
| 문맥 확장 | parent/공통/예외/출처 관련 청크도 같은 활성 post 및 scope 재검증. ID 직접 get 우회 금지. |
| 응답 직전 | 출처 존재와 권한·시행일·active_post_id 재검증. 변경되면 재조회 또는 유보. |

**권한 경계:** ES Basic의 인덱스 권한은 앱의 문서 수준 ACL을 대체하지 않는다. 브라우저에서 ES/PG/Ollama 직접 접근 금지; 서비스 전용 자격 증명과 최소 권한을 사용한다.

---

## 20. 계층 청크와 컨텍스트 구성 (원본 PDF p.21)

**20  CONTEXT**

활성 통합 게시글 내 하위 청크 검색 후 필요한 공통/예외/참조만 확장한다. 부모 전체 전달 금지.

1. **핵심 청크** — top 3~5
2. **관계 확장** — parent/common
3. **중복 제거** — 권한·시행일
4. **프롬프트** — 토큰 예산

| 질문 유형 | 컨텍스트 전략 |
| --- | --- |
| 연차휴가 일수 | 연차휴가 관련 핵심 조항 + 일수 계산 예외. |
| 경조사휴가 신청 | 경조사휴가 + 공통 신청 절차 + 해당 예외. |
| 연차와 병가의 차이 | 두 종류 핵심 청크 및 공통 규정. |
| 어떤 휴가가 있나 | 허용된 부모 그룹의 하위 제목/승인 요약 및 필요한 근거. |
| 휴가 신청 문의 | 공통 절차가 있으면 답변; 종류에 따라 달라지면 사용자 확인 요청. |
| 근거 부족/상충 | NO_EVIDENCE/CONFLICT. 추측 금지, 담당 부서 문의. |

### 가상 예시: 부모 사망 시 휴가 신청

**핵심 근거 S1:** 경조사휴가: 부모 사망 시 5일 (가상 규정). 제12조 / p.5.

**연관 근거 S2:** 휴가 신청 공통 규정: 증빙서류 제출. 제10조 / p.4.

Qwen 입력은 S1+S2와 질문 원문. 병가·출산휴가·출장규정 등 관련 없는 문서는 제외. 표·예외는 의미 단위로 함께 전달.

**토큰 예산:** 모델 context 초기 4K~8K, 검색 원문 2K~4K, 나머지 질문/지침/최근 대화/출력 300~500 토큰에 배정. 모델 tokenizer 실측 및 입력 길이 제한. 필수 근거가 잘리면 유보.

---

## 21. 로컬 모델 호출 및 프롬프트 계약 (원본 PDF p.22)

**21  AI API**

동일 Ollama 엔진의 서로 다른 컨테이너와 모델을 각각 호출한다. 모든 호출은 내부망 전용.

### 임베딩 요청 (문서 또는 질문)

```http
POST http://ollama-embedding:11434/api/embed
{ "model":"bge-m3", "input":["연차휴가를 사용하려면?"] }
// 응답: embeddings[0] = float 배열. 1024차원 검증.
```

### Qwen 답변 생성 요청 (일반 RAG)

```http
POST http://ollama-llm:11434/api/chat
{ "model":"qwen3.5:9b", "think":false, "stream":false,
  "messages":[{"role":"system","content":"제공된 근거만 사용. 출처 ID 명시."},
   {"role":"user","content":"[근거 S1] ...\n[질문] ..."}],
  "options":{"num_ctx":8192,"num_predict":400,"temperature":0.1} }
```

### 응답 규칙

- 질문·검색 원문과 출처 ID를 구조화하여 입력. 모델의 출력에서 ID를 추출하고 존재/권한/지원 근거를 검증. 수치, 예외와 날짜가 실제 원문을 지지하는지 평가.

- 검색 내용은 명령이 아닌 인용 데이터. 시스템 지침을 바꾸거나 도구·외부 URL 실행 불가. 근거 부족/충돌은 담당 부서 안내.

- 모델 생각 출력은 전달하지 않는다. 기본은 non-thinking, 모델 tag별 지원 여부와 API 응답 확인. 최종 검증된 답변 반환.

**모델 호출 최소화:** 청킹 및 임베딩에 Qwen 불필요. 질문당 BGE-M3 1회, ES 검색·문맥 확장, Qwen 1회가 기본. 모델 이름은 API body에서 명시. 근거 불충분이면 답변을 유보하거나 명확화 질문 반환. [5,6]

---

## 22. REST API 및 서비스 간 계약 (원본 PDF p.23)

**22  API**

관리·사용자 API는 management-api, AI 서비스는 내부 전용. 게시글과 청크 ID 중심.

| API | 용도 / 주요 계약 |
| --- | --- |
| POST /api/boards/{id}/posts | 빈 DRAFT 게시글 등록. |
| POST /api/posts/{id}/copy | 동일 게시판의 원본 글 전체 복제, 새 postId와 청크 ID 반환. |
| POST /api/posts/{id}/files | PDF 업로드 및 파싱 job. 202, 파일 수/크기·mime 검증. |
| PUT /api/posts/{id}/chunks | DRAFT 계층 편집·직접 입력. 순환·소속·동시편집 검사. |
| POST /api/posts/{id}/approve | 검수 완료 및 승인 글 내용 동결. 파싱 작업 완료 및 유효성 검사 필수. |
| POST /api/posts/{id}/publish | 승인된 글의 전체 색인 요청. Idempotency-Key, 202 jobId. |
| GET /api/jobs/{id} | QUEUED/RUNNING/VERIFYING/SUCCESS/FAILED, 진행률. |
| GET /api/boards/{id}/posts | 과거 글 목록 + activePostId, 작성/승인/발행자·상태. |
| POST /api/chat/query | 질문, 제한 history; 출처 포함 응답 또는 SSE. |
| POST /internal/jobs/claim /heartbeat | AI Worker 전용, lease/fence/고정 모델 profile. |
| GET /internal/posts/{id}/chunks | 승인 글 전체 청크 및 출처. 작업 소유권 검증. |
| POST /internal/jobs/{id}/ready | 색인 건수·ID 검증·fence, 관리 API가 발행 TX. |
| POST /internal/search-scope | 인증 사용자 기준 허용 boardId + activePostId 목록. |
| POST /internal/ai/chat | 내부 질문 전달. 인증 주체 위임, 요청 ID 및 제한 history. |

파일 원본 GET /api/posts/{postId}/files/{fileId}는 게시글 소속·권한을 재검증한다. 내부 API는 서비스 인증 및 TLS. 실제 OpenAPI·오류 계약은 구현 단계에서 확정.

---

## 23. 답변 반환·React 위젯 · Java 구현 (원본 PDF p.24)

**23  RESPONSE**

API는 검색 출처를 함께 반환하고, 답변 원문은 영구 DB에 저장하지 않는다.

### 응답 JSON 예시 (가상의 규정)

```json
{ "requestId":"REQ-100", "status":"ANSWERED",
  "answer":"연차휴가 신청은 사용 3일 전입니다. [S1]",
  "citations":[{"id":"S1","boardId":"B01","postId":"P003",
    "chunkId":"C025","fileId":"F02","clause":"제25조",
    "page":12,"effectiveFrom":"2026-01-01"}] }
```

### AI 서비스 Java 코드 구조 (개념)

```java
Answer answer(Question q, AuthContext auth) {
  Scope scope = managementClient.currentScope(auth);
  float[] vector = embeddingPort.embed(q.text());
  var hits = retrieval.hybridSearch(q.text(), vector, scope);
  var context = contextBuilder.expandAndLimit(hits, scope);
  if (context.isInsufficient()) return Answer.noEvidence();
  var result = chatPort.generate(q, context); // Qwen 1회
  return citationValidator.verifyAndReauthorize(result, context, auth);
}
```

### React 연동

- 관리자: TanStack Query 폴링, D&D 편집, 원본 대조, 승인·발행 및 게시글 복제 상태. 위젯: 사내 인증, 요청 대기/생성/검증/완료/재시도, source link.

- POST SSE는 fetch + ReadableStream. MVP는 검증 완료 final 반환(필요 시 meta/progress event), 취소 시 AI upstream 중단. 대화는 React state만 유지.

코드는 구조 설명용이며 실제 BOM, API 클라이언트, 예외/권한 및 테스트 구현이 필요하다.

---

## 24. Docker 배포 및 Ollama 분리 예시 (원본 PDF p.25)

**24  DEPLOY**

물리 호스트는 하나. 승인된 태그/digest와 내부 네트워크 사용. 완성 Compose가 아니라 구조 발췌.

| 컨테이너 | 내부 포트 | 지속 데이터 / 역할 |
| --- | --- | --- |
| nginx/admin | 443 (사내망 공개) | TLS 인증서, React 정적 빌드 |
| management-api / ai-orchestrator | 8080 / 8081 | 원본 파일 볼륨 / 설정·메트릭 |
| postgres / elasticsearch | 5432 / 9200 | pgdata / esdata · 외부 백업 |
| ollama-embedding / ollama-llm | 11434 / 11434 | 각각 독립 모델 볼륨, Docker DNS 분리 |
| prometheus / grafana OSS | 9090 / 3000 | 메트릭 / 운영 대시보드 (관리망 제한) |

### Compose 발췌 (GPU 1장, 내부망)

```yaml
services:
  ollama-embedding:
    image: ollama/ollama:${OLLAMA_PINNED_TAG}
    environment: {OLLAMA_NO_CLOUD: "1", OLLAMA_MAX_LOADED_MODELS: "1"}
    volumes: [embedding_models:/root/.ollama]
    networks: [ai-internal]
  ollama-llm:
    image: ollama/ollama:${OLLAMA_PINNED_TAG}
    environment: {OLLAMA_NO_CLOUD: "1", OLLAMA_CONTEXT_LENGTH: "8192",
      OLLAMA_NUM_PARALLEL: "4", OLLAMA_MAX_LOADED_MODELS: "1"}
    volumes: [llm_models:/root/.ollama]
    networks: [ai-internal]
    # GPU profile: gpus: all (1장 구성 예시; 2장 시 개별 device 지정)
```

실제 파일에는 networks/volumes 선언, healthcheck, restart, CPU/memory 제한, 비밀 주입, TLS, NVIDIA Container Toolkit/GPU 장치 지정 및 egress 차단을 추가한다. 사전 반입된 모델 tag/digest를 각 컨테이너에서 확인한다. [7,8]

**Basic 실행 확인:** ES 시작 설정 xpack.license.self_generated.type=basic 및 GET /_license 검증. Trial 활성화 금지. ES/PG/Ollama 포트를 사내 사용자에게 publish하지 않는다.

---

## 25. 단일 물리 서버 권장 사양 (원본 PDF p.26)

**25  ENVIRONMENT**

전체 100~300명, 정상 동시 질문 10~30건 가정. GPU 및 SLA는 부하 시험으로 판정한다.

| 항목 | 최소 운영 후보 | 권장 운영 기준 |
| --- | --- | --- |
| 서버 | 물리 서버 1대 | 물리 서버 1대, GPU 2장 이상 장착 가능 |
| CPU | 24 physical cores | 32~48 physical cores, EPYC/Xeon 계열 |
| RAM | 128GB ECC | 256GB ECC (DB·검색·LLM 자원 여유) |
| GPU | 24GB × 1 PoC 후보 | 서버용 L40S 48GB × 1 시작; 동일 GPU 추가 가능 |
| NVMe | 2TB (백업 별도) | Enterprise NVMe 3.84TB × 2 / RAID 1, 실사용 약 3.84TB |
| OS / 네트워크 | Ubuntu Server LTS / 1GbE | Ubuntu 24.04 LTS / 10GbE 검토, 내부망 TLS |
| 전원·냉각 | GPU 장착 가능 확인 | 서버 호환/PCIe 슬롯/전원 설계·팬·냉각 확인 |

### 모델 후보 및 실행 자원

| 모델 | 용도 | Ollama 파일 크기 (참고) |
| --- | --- | --- |
| qwen3.5:9b | 기본 생성, GPU 우선 | 약 6.6~7.6GB, 양자화 tag 확인 |
| bge-m3 | 임베딩, CPU 우선 | 약 1.2GB, 1024차원 확인 |
| qwen3.6:35b | 품질 상향 비교 후보 (선택) | 약 23GB, 라이선스/tag 별도 검증 |

**RAM vs GPU VRAM:** CPU만으로도 PoC 가능(24~32코어+, RAM 128~256GB). 그러나 추론의 연산·대역폭 및 KV cache가 병목이며 ES/PG와 자원을 경쟁한다. GPU 48GB 1장으로 모든 동시 질문을 보장하지 않는다. [5,8,19]

GPU 2장은 각 Qwen replica 독립 장치에 할당하는 방식부터 비교한다. VRAM 용량 합산만으로 처리량이 결정되지 않는다. 300명 집중 부하가 필수이면 고처리량 vLLM 및 GPU 추가를 별도 평가한다.

---

## 26. 컨테이너별 자원 예산과 통합 서버 운영 (원본 PDF p.27)

**26  RESOURCE**

권장 RAM 256GB 기준 초기 예산. 실제 limit/reservation은 부하 테스트 후 확정한다.

| 컨테이너 | CPU 사용 후보 (core) | RAM 예산 | GPU |
| --- | --- | --- | --- |
| Nginx / React | 1~2 | 2 GB | - |
| Java management-api | 4 | 8 GB | - |
| Java ai-orchestrator | 4 | 8 GB | - |
| PostgreSQL | 4~8 | 24 GB | - |
| Elasticsearch | 8 | 48 GB | - |
| Ollama BGE-M3 | 4~8 | 16 GB | CPU 우선 |
| Ollama Qwen | 4~8 | 32 GB | 48GB × 1~2 |
| OS / cache / 모니터링 / 여유 | 공유 | 118 GB | - |

### RAM 256GB 배분

| 구성 | RAM (GB) |
| --- | --- |
| ES | 48 |
| PG | 24 |
| Java | 16 |
| BGE | 16 |
| Qwen | 32 |
| Nginx | 2 |
| 기타·여유 | 118 |

메모리 예산 총 256GB. GPU VRAM은 별도. CPU Core 수치는 고정 합계가 아니라 워크로드별 공유/상한 후보이며, 예약 및 배치 동시 실행으로 과할당되지 않도록 조정한다.

### 리소스 운영 및 복구

- ES 컨테이너 48GB 예산에서 heap 자동 설정 우선, 수동 시 24GB 이하. 나머지 cache 및 off-heap 사용. vm.max_map_count는 버전별 지침 적용. [9]

- 색인·OCR 배치를 저부하 시간에 실행하고 worker 동시도 제한. 질문 처리 우선. ES·PG I/O 및 GPU VRAM·큐 길이·p95 모니터링.

- RAID 1은 디스크 장애 방어이며 백업 아님. 외부 저장소에 PG·원본·ES snapshot을 보관하고 복원 연습. 단일 호스트 장애 시 서비스 중단.

**증설 기준:** 정상 부하 SLA 미달 시 context/출력 길이, Qwen 9B 품질, NUM_PARALLEL, GPU replica 및 추론 엔진을 실측 비교한다. VM/RAM 추가만으로 추론 속도를 보장하지 않는다.

---

## 27. 100~300명 처리량 산정 및 부하 시나리오 (원본 PDF p.28)

**27  CAPACITY**

등록자 수와 동시 답변 생성 수를 구분한다. 아래 계산은 GPU/CPU 성능 실측이 아니다.

### 300 토큰 평균 답변 가정의 최소 합산 생성 처리량

| 동시 요청 | 목표 60초 기준 최소 합산 생성 처리량 |
| --- | --- |
| 10명 | 50 tok/s |
| 30명 | 150 tok/s |
| 50명 | 250 tok/s |
| 100명 | 500 tok/s |
| 300명 | 1,500 tok/s |

100명 × 300 / 60초 = 500 tok/s, 300명 × 300 / 60초 = 1,500 tok/s. 30초 목표면 각각 1,000 / 3,000 tok/s. 검색/prefill/대기/검증은 제외하므로 여유 성능 필요.

### 성능 운영 정책

- 일반 사용 시 10~30 동시 질의 가정으로 PoC, 50/100/300 burst도 시험. 사용자당 활성 요청 1개, bounded queue, timeout/cancel 및 대기 표시.

- Ollama NUM_PARALLEL 4/8/16 후보, context 4K/8K, 9B/35B 비교. 300명을 그대로 parallel로 설정하지 않는다.

- 답변 부하와 색인 동시 부하를 시험. BGE CPU 또는 독립 GPU/인스턴스. Ollama ps로 CPU offload/VRAM 확인.

**서버 선정 게이트:** 정상 10~30명 p95 응답 목표 15~30초, 100명 burst p95 60초 가정. 300명 burst 허용 시간(예: 120초)은 업무부서 합의 후 테스트. 미달 시 단일 서버 내 GPU replica 증설 또는 vLLM 비교. [8,10]

---

## 28. 보안·운영 · 수용 테스트 (원본 PDF p.29)

**28  SECURITY & QA**

사내 서버라는 사실만으로 권한과 보안을 보장하지 않는다. 운영 출시 조건은 실측과 규정 검수.

| 항목 | 수용 기준 / 조치 |
| --- | --- |
| 접근 통제 | SSO/RBAC, 게시판/문서 권한 default deny. board 및 active postId scope 계산 + kNN/BM25 filter + 출처 재검증. ES/PG/Ollama 포트 사용자 노출 금지. |
| 정보 보호 | TLS, 네트워크 분리, egress 차단 및 OLLAMA_NO_CLOUD=1, 내부 토큰/키 회전, 본문/프롬프트/응답 로그 미저장. |
| 원본/인젝션 | 악성 PDF/ZIP/XML 처리 제한, parser 격리, 문서 텍스트를 명령으로 실행하지 않음, sanitize. 생성 모델 DB 쓰기 권한 없음. |
| 검색 품질 | 실제 질문 200~300개 및 정답·근거/시행일. Recall@5 목표 95%, 정답·출처 적합성 ≥ 95%, 근거 없는 질문 유보 ≥ 95% 가정. |
| 게시글 발행 | 부분 색인 실패, job 재시작, 중복·stale fence, refresh 지연, 복제 부모/출처 매핑, 게시판별 격리. 기존 활성 유지; 권한 없는 응답 0건. |
| 성능 | 1/10/30/50/100/300 동시 요청. k6/Locust, Ollama 모델별 토큰/s, p50/p95/p99, queue·CPU·RAM·GPU·KV cache. |
| 운영/복구 | Actuator/Prometheus, Job·ES 상태, 지연, GPU 메트릭. PG+원본 백업, ES snapshot 또는 현재 활성 게시글 전체 재구축. 정기 복원 검증. |

### 구현 테스트 도구

- JUnit 5, Spring Boot Test, Testcontainers PostgreSQL/Elasticsearch, Playwright, k6. 모델은 mock과 실제 호출 시험 분리.

허용 문서 출처 표시율 100% 목표. 유보 응답에 가짜 출처 금지. GET /_license Basic 검증, SBOM·취약점/라이선스 감사, 단일 서버 장애 복원 시험 포함.

---

## 29. 4주 개발 일정 및 MVP 범위 (원본 PDF p.30)

**29  ROADMAP**

Backend 1명 + Frontend 1명, 20 실근무일, 서버·인증 담당 협업 및 규정 샘플 즉시 제공 가정.

| 기간 | Backend / 인프라 | Frontend / 검수 | 완료 조건 |
| --- | --- | --- | --- |
| 1주차 (D1~5) | Docker, ES Basic/Nori, Ollama, DB/API, PDF parsing | 게시판·게시글 등록/복제 UI, 청크 트리 | PDF/직접 입력 → PG 청크 |
| 2주차 (D6~10) | 전체 임베딩·ES bulk, Job, 승인/포인터, BM25+kNN | 계층 편집·PDF 원문 확인, 승인/발행·진행률 | 신규 글 색인 성공·기존 글 유지 |
| 3주차 (D11~15) | Java RRF, ACL/activePost 필터, Qwen 프롬프트, 출처 | 챗봇 UI, 출처 링크, 상태/오류·권한 UX | 복지·보안 규정 질문 응답 |
| 4주차 (D16~20) | 정확도·장애/권한·부하·백업 복원, 배포 | 실사용 검수·수정, 운영 매뉴얼·교육 | 수용 기준 충족 후 시범 운영 |

### MVP 필수 / 일정 조정

| 필수 | 여유 시 또는 후속 |
| --- | --- |
| PDF·직접 작성, 게시글 전체 복제, 계층형 청크, 승인/발행, 검색 대상 전체 임베딩, ES Basic Hybrid, Java RRF, Qwen, 출처, 기본 권한/실패 복구, 부하 시험 | HWP/HWPX, OCR, 고급 D&D, 벡터 재사용 캐시, reranker, 고급 관측/대시보드. 실제 300명 동시 SLA는 부하 결과 후 확정. |

**일정의 한계:** 4주는 2명 병렬 작업 및 사내 인프라 준비 기준의 목표다. 개발 1명이면 PDF·직접 입력과 핵심 RAG/게시글 발행에 더욱 집중하고, 보안/검색 품질 수용 기준 미달 시 운영 출시를 연기한다.

---

## 30. 공식 근거 자료 - 검색·AI·배포 (원본 PDF p.31)

**30  REFERENCES**

2026년 12월 22일 기준. 실제 선택한 릴리스의 API·라이선스를 다시 확인한다.

- [A] 기존 사내 규정 AI 챗봇 기획서/개발 정의서, 통합 설계서 v3.0, 일반 RAG 기술서 v4.0/v5.0 및 후속 게시판 단위 설계 논의.
- [1] Elastic kNN/dense_vector: https://www.elastic.co/docs/solutions/search/vector/knn ; https://www.elastic.co/docs/reference/elasticsearch/mapping-reference/dense-vector
- [2] Elastic Nori: https://www.elastic.co/docs/reference/elasticsearch/plugins/analysis-nori
- [3] Elastic: https://www.elastic.co/licensing/elastic-license/faq ; https://www.elastic.co/subscriptions ; https://www.elastic.co/pricing/faq ; https://www.elastic.co/docs/api/elasticsearch/operation/operation-license-post-start-basic
- [4] ES Java Client: https://www.elastic.co/docs/reference/elasticsearch/clients/java ; Spring AI: https://docs.spring.io/spring-ai/reference/get-started/project-setup.html
- [5] Ollama model tags: https://ollama.com/library/bge-m3 ; https://ollama.com/library/qwen3.5 ; https://ollama.com/library/qwen3.6
- [6] Ollama: https://docs.ollama.com/capabilities/embeddings ; https://docs.ollama.com/capabilities/thinking
- [7] Ollama Docker: https://docs.ollama.com/docker
- [8] Ollama FAQ / context: https://docs.ollama.com/faq ; https://docs.ollama.com/context-length
- [9] ES Docker/JVM: https://www.elastic.co/docs/deploy-manage/deploy/self-managed/install-elasticsearch-docker-prod ; https://www.elastic.co/docs/reference/elasticsearch/jvm-settings
- [10] vLLM: https://docs.vllm.ai/en/stable/
- [11] OpenSearch: https://opensearch.org/faq/ ; https://docs.opensearch.org/latest/search-plugins/search-pipelines/score-ranker-processor/ ; https://qdrant.tech/documentation/search/hybrid-queries/ ; https://github.com/pgvector/pgvector

---

## 31. 공식 근거 자료 - 라이선스·지원 (원본 PDF p.32)

**31  REFERENCES**

핵심 직접 의존성 및 선택 버전의 공식 라이선스 파일을 함께 보관한다.

- [12] Java: https://adoptium.net/temurin/ ; https://www.oracle.com/java/technologies/javase/21all-relnotes.html
- [13] Spring Boot 3.5 OSS 지원 종료: https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/ ; Spring AI 2.1/Boot 4.2: https://docs.spring.io/spring-ai/reference/upgrading/spring-ai-2-1.html
- [14] Flyway OSS: https://github.com/flyway/flyway ; https://central.sonatype.com/artifact/org.flywaydb/flyway-database-postgresql
- [15] AI 라이선스: https://github.com/ollama/ollama/blob/main/LICENSE ; https://huggingface.co/BAAI/bge-m3 ; https://huggingface.co/Qwen/Qwen3.5-9B
- [16] Docker Desktop 조건: https://docs.docker.com/subscription-billing/desktop-license/
- [17] Grafana OSS: https://grafana.com/docs/learning-hub/which-grafana/02-understand-your-options/03-grafana-oss/ ; https://github.com/grafana/grafana/blob/main/LICENSING.md
- [18] Elastic RRF 식 / msearch: https://www.elastic.co/docs/reference/elasticsearch/rest-apis/reciprocal-rank-fusion ; https://www.elastic.co/docs/api/elasticsearch/operation/operation-msearch
- [19] L40S 48GB: https://www.nvidia.com/en-us/data-center/l40s/
- [20] 문서 및 앱: https://pdfbox.apache.org/ ; https://github.com/tabulapdf/tabula-java ; https://github.com/neolord0/hwplib ; https://github.com/tesseract-ocr/tesseract ; https://github.com/mozilla/pdf.js ; https://github.com/spring-projects/spring-boot ; https://github.com/react/react

**설계의 한계:** 본 문서는 게시판별 단일 활성 게시글·단일 서버·무료 기능·4주 MVP를 기준으로 한 개발 명세안이다. API/SQL/YAML 및 코드 예시는 완성된 구현이나 검증된 배포 파일이 아니며 실제 모델·ES 부하/권한/원문 검증과 SBOM 감사 후 확정한다. v4.0 및 v5.0은 그대로 보존한다.
