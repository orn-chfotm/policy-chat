# Backend 기술 스택 / 구조

> 바탕: cashnest-backend 문서. 업무 규칙은 [docs/project](../../../docs/README.md)를 따르고 이 문서는 BE 기술 내용만 다룬다.

## 1. 기술 스택

| 구분 | 선택 | 비고 |
|---|---|---|
| 언어 | Java 21 (Temurin) | |
| 프레임워크 | Spring Boot 4.2.0 | webmvc, validation, data-jpa, flyway, actuator |
| 빌드 | Gradle (Kotlin DSL) | |
| ORM / DB | Spring Data JPA, PostgreSQL JDBC | |
| 동적 쿼리 | QueryDSL (`io.github.openfeign.querydsl` 포크) | |
| 마이그레이션 | Flyway OSS | `spring-boot-starter-flyway` + `flyway-database-postgresql` |
| 모델 호출 | Spring AI 2.1.0 (Ollama) | 호출 어댑터로만 사용([연동](integration/01-external-port.md)) |
| 검색 | Elastic Java Client | ES 서버와 호환되는 버전 |
| PDF | PDFBox, Tabula-java | 별도 프로세스(`parsing/extract`)에서만 쓴다 |
| API 문서 | springdoc-openapi | |
| 코드 생성 | Lombok | `@RequiredArgsConstructor`, `@NoArgsConstructor`만 |
| 테스트 | JUnit 5, Mockito, AssertJ, Testcontainers | PostgreSQL, Elasticsearch |

- Spring Security는 지금 넣지 않는다. 사용자 식별이나 관리자 로그인을 도입할 때 추가한다([결정 D-03](../../../docs/project/overview/03-decisions.md)).

### 시작 버전

cashnest에서 함께 동작한 조합에서 시작했다. 이 조합의 빌드와 기동을 확인했다(2026-12-23).

| 항목 | 버전 |
|---|---|
| Gradle wrapper | 9.9.3 |
| Spring Boot / dependency-management | 4.2.0 / 1.1.7 |
| Spring AI BOM | 2.1.0 |
| springdoc-openapi-starter-webmvc-ui | 3.2.1 |
| querydsl-jpa / querydsl-apt | 7.8.2 / 7.8 |
| PostgreSQL 이미지 | `postgres:16-alpine` |
| Elasticsearch 서버 / Nori | 9.5.6 (`docker/elasticsearch/Dockerfile`) |
| Elastic Java Client | 9.5.6 (Spring Boot 4.2.0이 관리) |
| PDFBox / Tabula-java | 2.0.37 / 1.0.5 |
| testcontainers-postgresql / testcontainers-elasticsearch | 2.0.5 (Spring Boot 4.2.0이 관리) |

- Spring Boot를 올리면 Elastic Java Client 버전이 바뀐다. ES 이미지도 같은 버전으로 맞춘다.
- PDFBox는 2.x에 고정한다. Tabula-java 1.0.5가 2.x에 의존한다.

## 2. 패키지 구조 (DDD)

```text
policy-chat-backend/src/main/java/com/easypolicy/
├─ global/        # config, domain(BaseTimeEntity), error, response
├─ board/         # 게시판, active_post_id
├─ post/          # 게시글 상태·복제·승인, 파일, 청크 트리, 청크 관계
├─ parsing/       # PDF 업로드, 텍스트 추출, 자동 청킹, parse_jobs
├─ indexing/      # 발행 요청, indexing_jobs, Worker, 검증, 발행 전환
├─ search/        # SearchPort, ES 색인·검색, RRF
├─ ai/            # EmbeddingPort, ChatPort, Ollama 어댑터
└─ chat/          # 질문 API, ContextBuilder, CitationValidator
```

각 도메인은 필요한 것만 둔다: `controller / service / repository / domain / dto / code`. 외부 시스템을 쓰는 `ai`, `search`는 `port / adapter`를 둔다.

### 의존 방향

```text
chat     → board, post, search, ai
indexing → board, post, search, ai
parsing  → post
post     → board
search, ai → (업무 도메인을 import하지 않는다)
global   → (도메인을 import하지 않는다)
```

- 레이어는 `controller → service → repository` 단방향이다. 다른 도메인은 그 도메인의 service로 호출하고 repository를 직접 쓰지 않는다.
- `active_post_id`는 `board`가 `Long` 값으로 가진다. `board`가 `Post` Entity를 참조하면 `post → board`와 순환한다. DB에는 같은 게시판 소속 FK를 둔다.
- 반대 방향이 필요하면 아래쪽 도메인이 interface를 선언하고 위쪽이 구현한다. 예: 승인할 때 파싱 완료를 확인하는 interface는 `post`가 선언하고 `parsing`이 구현한다. 게시글 삭제도 같다. `post`가 추출 Job과 색인 기록을 확인·삭제하는 interface를 선언하고 `parsing`·`indexing`이 구현하며, 호출 순서(잠금 순서)는 `post`의 삭제 service가 정한다.
- 업로드 API는 `parsing`, 발행 API는 `indexing`, 게시글 삭제 API는 `post`의 controller가 맡는다. 경로가 `/api/posts/...`여도 도메인 의존은 위 방향을 지킨다.

## 3. 구현 규약

| 항목 | 규약 |
|---|---|
| 오류 | `@RestControllerAdvice` 한 곳, 도메인별 예외 코드 enum ([예외](exception/01-exception.md)) |
| Entity | `BaseTimeEntity` 상속(생성/수정 시각), 연관관계 `LAZY`, PK는 `Long` IDENTITY ([Entity](persistence/02-entity.md)) |
| 주입 | 생성자 주입 ([생성자 주입](injection/01-constructor.md)) |
| JSON | Jackson 3. `ObjectMapper` 등은 `tools.jackson.*`, 어노테이션은 `com.fasterxml.jackson.annotation` |
| JPA | `spring.jpa.open-in-view: false` |
| 설정 | `application.yml`(공통), `application-local.yml`, `application-prod.yml`로 나누고 접두사별 `@ConfigurationProperties` record로 주입받는다. `@Value`는 쓰지 않는다. 비밀값은 커밋하지 않는다 ([설정값](config/01-properties.md)) |
| 모델 설정 | 임베딩 모델은 모든 환경에서 같아 `application.yml`에, 주소와 답변 생성 모델은 프로파일별 yml에 둔다. 코드에 적지 않는다 |
| 로그 | 규정 본문, 질문, 프롬프트, 답변을 남기지 않는다 |
| 주석 | 한글. 영어는 식별자·기술 용어에만 ([기준](../../../.claude/docs/ai-process/05-code-language.md)) |
