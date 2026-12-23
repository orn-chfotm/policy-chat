# 수용 기준과 테스트

> 근거: 기술서 v6.0 §06, §28

## 1. 수용 기준

| 항목 | 기준 |
|---|---|
| 평가 데이터 | 실제 질문 200~300개와 정답·근거/시행일 |
| 검색 | Recall@5 목표 95% |
| 답변 | 정답·출처 적합성 ≥ 95% (가정) |
| 유보 | 근거 없는 질문의 유보 ≥ 95% (가정) |
| 출처 | 허용 문서 출처 표시율 100% 목표. 유보 응답에 가짜 출처 금지 |
| 권한 | 권한 없는 응답 0건. 사용자 식별을 도입한 뒤 적용 |
| 성능 | [infra/server/01-capacity](../infra/server/01-capacity.md) 3절 |
| 라이선스 | `GET /_license` Basic 확인, SBOM·취약점/라이선스 감사 |

품질·성능 기준은 운영 모델로 판정한다.

## 2. 필수 시험 시나리오

- 발행: 부분 색인 실패, job 재시작, 중복·stale fence, refresh 지연, 복제 시 부모/출처 매핑, 게시판별 격리. 모든 실패에서 기존 활성 글이 유지되어야 한다.
- 성능: 1/10/30/50/100/300 동시 요청. 모델별 토큰/s, p50/p95/p99, queue·CPU·RAM·GPU·KV cache 측정.
- 복구: 단일 서버 장애 복원 시험.

## 3. 테스트 도구

| 도구 | 용도 |
|---|---|
| JUnit 5, Spring Boot Test | Java 테스트 |
| Testcontainers | PostgreSQL/Elasticsearch. Testcontainers Cloud는 쓰지 않음 |
| Playwright | 브라우저 테스트 |
| k6 / Locust | 부하 시험 |

모델은 mock을 쓰는 시험과 실제 호출 시험을 분리한다.
