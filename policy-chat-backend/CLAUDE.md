# Backend

Java 21, Spring Boot, JPA, PostgreSQL, Elasticsearch, Spring AI(Ollama). 프로젝트 전체 문서는 [docs/README.md](../docs/README.md)를 따른다.

- 업무와 AI를 한 프로젝트로 구현하고 도메인 패키지로 나눈다. 작업 전 [01-stack-and-structure.md](.claude/rules/01-stack-and-structure.md)와 아래 목록에서 해당 규칙을 확인한다.
- 구현 규칙은 주제별 md로 나눈다. 문서를 추가하면 이 목록도 갱신한다.

## 규칙 (`.claude/rules/`)
- [01-stack-and-structure.md](.claude/rules/01-stack-and-structure.md) — 기술 스택, 도메인 패키지, 의존 방향, 구현 규약
- [persistence/01-repository.md](.claude/rules/persistence/01-repository.md) — Repository 분리, 쿼리 방식 선택(JPA 기본 기능 1순위, 직접 쿼리 조건, `@Query`·QueryDSL·native), 체크리스트, 예시
- [persistence/02-entity.md](.claude/rules/persistence/02-entity.md) — Entity 생성·상태 변경
- [dto/01-record.md](.claude/rules/dto/01-record.md) — DTO record, 불변성, projection
- [dto/02-conversion.md](.claude/rules/dto/02-conversion.md) — DTO ↔ Entity 변환
- [dto/03-validation.md](.claude/rules/dto/03-validation.md) — 입력 검증
- [exception/01-exception.md](.claude/rules/exception/01-exception.md) — 예외 구조, 코드 enum, 처리, 로그
- [api/01-response.md](.claude/rules/api/01-response.md) — 성공·실패·페이지 응답 형식
- [api/02-swagger.md](.claude/rules/api/02-swagger.md) — Swagger 문서화
- [comment/01-javadoc.md](.claude/rules/comment/01-javadoc.md) — Javadoc 대상과 내용
- [injection/01-constructor.md](.claude/rules/injection/01-constructor.md) — 생성자 주입, Lombok 범위
- [config/01-properties.md](.claude/rules/config/01-properties.md) — 설정값 위치(공통·local·prod·환경 변수), Properties record와 중첩 객체, 값 검사, 테스트
- [integration/01-external-port.md](.claude/rules/integration/01-external-port.md) — Ollama·Elasticsearch 연동, Worker 트랜잭션
- [test/01-test.md](.claude/rules/test/01-test.md) — 테스트 실행과 필수 대상
