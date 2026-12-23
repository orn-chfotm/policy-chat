# Backend

Java 21, Spring Boot, JPA, PostgreSQL, Elasticsearch, Spring AI(Ollama). 프로젝트 전체 문서는 [docs/README.md](../docs/README.md)를 따른다.

- 업무와 AI를 한 프로젝트로 구현하고 도메인 패키지로 나눈다. 작업 전 [docs/01-stack-and-structure.md](docs/01-stack-and-structure.md)와 아래 목록에서 해당 규칙을 확인한다.
- 구현 규칙은 주제별 md로 나눈다. 문서를 추가하면 이 목록도 갱신한다.

## 문서
- [01-stack-and-structure.md](docs/01-stack-and-structure.md) — 기술 스택, 도메인 패키지, 의존 방향, 구현 규약
- [persistence/01-repository.md](docs/persistence/01-repository.md) — JPA / QueryDSL Repository 분리, 쿼리 규칙
- [persistence/02-entity.md](docs/persistence/02-entity.md) — Entity 생성·상태 변경
- [dto/01-record.md](docs/dto/01-record.md) — DTO record, 불변성, projection
- [dto/02-conversion.md](docs/dto/02-conversion.md) — DTO ↔ Entity 변환
- [dto/03-validation.md](docs/dto/03-validation.md) — 입력 검증
- [exception/01-exception.md](docs/exception/01-exception.md) — 예외 구조, 코드 enum, 처리, 로그
- [api/01-response.md](docs/api/01-response.md) — 성공·실패·페이지 응답 형식
- [api/02-swagger.md](docs/api/02-swagger.md) — Swagger 문서화
- [comment/01-javadoc.md](docs/comment/01-javadoc.md) — Javadoc 대상과 내용
- [injection/01-constructor.md](docs/injection/01-constructor.md) — 생성자 주입, Lombok 범위
- [integration/01-external-port.md](docs/integration/01-external-port.md) — Ollama·Elasticsearch 연동, Worker 트랜잭션
- [test/01-test.md](docs/test/01-test.md) — 테스트 실행과 필수 대상
