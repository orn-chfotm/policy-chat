---
paths:
  - "src/test/**"
---

# 테스트 (JUnit 5, Testcontainers)

- 실행: `policy-chat-backend`에서 `./gradlew test`. Docker가 실행 중이어야 한다.
- DB 테스트는 `@SpringBootTest` + Testcontainers의 실제 PostgreSQL(`postgres:16-alpine`)에서 한다. H2는 쓰지 않는다.
- ES 테스트는 `org.testcontainers:testcontainers-elasticsearch`로 한다. 버전은 적지 않고 Spring Boot가 관리하는 값을 쓴다.
- ES 이미지는 `docker/elasticsearch/Dockerfile`로 빌드해 로컬 실행과 같은 ES와 Nori를 쓴다. 처음 빌드할 때는 Nori를 내려받으므로 인터넷이 필요하다. 테스트에서 라이선스가 `basic`인지 확인한다.
- 모델은 port를 mock으로 바꾼 테스트와 실제 Ollama를 부르는 테스트를 나눈다. 기본 `test`는 Ollama 없이 통과해야 한다.

## 필수 대상
1. DTO 제약의 경계값
2. API: 성공, 잘못된 요청 400, 없는 리소스 404, 상태 충돌 409
3. 직접 작성한 쿼리와 projection의 실행 결과
4. 게시글 상태 전이: DRAFT만 수정 가능, 승인 후 동결, 게시판별 PUBLISHED 최대 1개
5. 복제: 새 청크 id, 부모·관계·출처 재연결, 원본 불변
6. 청크 트리: 순환 거부, 다른 글의 부모·관계 거부, 동시 편집 충돌
7. 발행: 부분 색인 실패, Job 재시작, 중복 요청, 오래된 fence, 과거 글 재발행. 모든 실패에서 기존 활성 글이 유지된다
8. RRF: 중복 제거, 동점 정렬, 한쪽 결과만 있을 때
9. 질문 응답: 점수 하한에 걸리면 모델을 호출하지 않고 `NO_EVIDENCE`다. 전달하지 않은 출처 ID가 하나라도 있으면 답을 버리고 `NO_EVIDENCE`다. 용어가 다르거나 모델이 적은 대상이 원문에 없으면 답하지 않고 확인하며, 확인을 고르면 모델을 부르지 않는다. 인용이나 숫자가 원문과 맞지 않으면 확인하지 않고 `NO_EVIDENCE`다. 활성 글이 아닌 청크는 나오지 않는다
