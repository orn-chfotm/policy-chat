# 리뷰: 채팅 검색(①)과 설정 객체화

- 대상: `develop-chat-search` `b1260aee9350c54d5242b7f8bbacdba910e7ab61`. 기준 `develop` `17368db`
- 기준 문서: [기획](../pm/2026-12-28-chat-query.md) S-1~S-8, [통합 보고](../pl/2026-12-28-chat-search.md), `docs/project/ai/rag/01-query.md`, backend 규칙
- 판정: **통과**. 필수 지적은 없고 권장 지적이 3건이다.

## 1. 최종본과 검증 증거

- 시작할 때와 끝낼 때 모두 브랜치가 위 커밋이었다. 코드 변경은 없고, 추적하지 않는 파일은 지시서에 적힌 폴더 6개뿐이다.
- `4ed6d2e..b1260ae`는 PL 보고서만 더했다. 그래서 `4ed6d2e`의 전체 빌드를 재사용했고 테스트는 다시 실행하지 않았다.
- 빌드 로그(`pa3-build.log`, 18:27)가 `BUILD SUCCESSFUL`로 끝난 것을 확인했다. 404건, 실패 0, 건너뜀 5는 PA3의 단계 기록에 있는 값이다. 결과 XML은 그 뒤의 로컬 검색 실행이 덮어써서 직접 세지 못했다.
- 필터를 뺐을 때 테스트가 실패한다는 결과(PL 보고 3절)도 직접 재현하지 않았다. 대신 테스트의 자료와 단언이 그 조건을 구별하는지 읽어 확인했다.

## 2. 중점 확인

| 항목 | 결과 | 확인 내용 |
|---|---|---|
| 검색 범위 | 문제 없음 | `scopeFilters`가 BM25의 `bool.filter`, kNN의 `knn.filter`, 관련 청크의 `bool.filter`에 모두 들어간다. 관련 청크는 핵심 청크와 같은 `postId`도 요구한다. id로 직접 읽는 경로는 없다. `INACTIVE` 게시판을 포함하는 것은 데이터 모델 문서 103행과 같다 |
| 시행일 | 문제 없음 | 서울 날짜, 시작일 포함, 종료일 제외, 미지정 허용. 경계를 실제 ES로 시험한다 |
| RRF·중복·예산 | 문제 없음 | 순위는 1부터, 동점은 `postId`, `chunkId` 순이다. 예산을 넘는 핵심 청크부터 뒤 순위를 빼고, 관련 청크는 남은 예산에만 넣는다. 본문을 자르지 않는다 |
| 외부 오류 | 문제 없음 | msearch의 항목별 실패와 shard 실패를 모두 예외로 바꾼다. 서비스에 예외를 삼키는 곳이 없다. 예외 message에 ES의 `reason`을 넣지 않는다 |
| 스케줄 등록 | 문제 없음 | 3절 |
| 설정 누락 | 문제 없음 | `chat`, `parsing`, `storage`는 값이 없으면 시작에 실패한다. 테스트 설정에도 필요한 값이 있다. `indexing`은 R-1 |
| `RetrievalLiveTest` | 문제 없음 | DB 세션이 읽기 전용이고 `ddl-auto`는 `none`이다. 쓰는 Bean(Flyway, Worker, 스케줄러)이 없다. ES는 `searchHybrid`와 `findRelated`만 부른다. 질문과 제목은 git에서 제외된 `build/`에만 쓴다 |
| 비공개 내용 | 발견 없음 | 테스트 자료는 지어낸 규정이다. 브랜치 이력의 추가 줄을 "복지", "경조", "상조"로 찾아 기획서의 금지 문장 한 줄만 나왔다. 비공개 원문과 대조하지는 않았다 |
| 과한 추상화 | 없음 | 요구 밖의 기능이 없다. 남은 일은 PL 보고 5절에 적혀 있다 |

## 3. 스케줄 등록 변경

사용 중인 `spring-context-7.1.0`의 바이트코드로 확인했다. 실제 종료를 실행해 보지는 않았다.

| 동작 | 판단 |
|---|---|
| 시작 시점 | 두 방식 모두 컨텍스트가 준비된 뒤 `finishRegistration`에서 등록된다. 초기 지연은 0이다(테스트가 확인) |
| 간격 | 같은 `FixedDelayTask` 경로다. 간격이 null이면 `Interval must not be null`로 시작에 실패한다 |
| 예외 뒤 계속 실행 | 두 방식 모두 같은 `TaskScheduler.scheduleWithFixedDelay`를 거친다 |
| 종료 | 두 방식 모두 `cancel(false)`로 취소한다. 실행 중인 작업을 취소로 끊지 않는다 |
| 끄기 | `enabled=false`면 작업을 등록하지 않는다. 키가 없으면 켜진다 |

## 4. 지적

| ID | 심각도 | 위치 | 내용 | 수정점 |
|---|---|---|---|---|
| R-1 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/indexing/service/IndexingProperties.java:22` | 지시서의 사용자 결정은 `indexing`도 `@Validated` 대상으로 적었지만 PL은 범위 밖으로 두었다. 숫자 키가 빠지면 0이 되어 시작에 성공한다. `embedding-batch-size`가 0이면 `IndexingWorker.java:114`의 반복이 앞으로 가지 않는다. `lease` 등 간격이 빠지면 실행 중에 실패한다. 전부터 있던 틈이고 지금 `application.yml`에는 값이 모두 있다 | `@Validated`와 `@NotNull`, `@Positive` 등을 붙이고 누락 테스트를 더한다. 뒤로 미루면 2단계 작업 목록에 올린다 |
| R-2 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/chat/service/RetrievalService.java:28` | `(\d+)\s*조`가 조항이 아닌 말도 잡는다. "4조 3교대 수당"은 `제4조`가 되어 관계없는 제4조 청크에 가중치 10이 붙고 상위 5개를 차지할 수 있다. 2단계에서는 조항 번호가 일치하면 점수 하한을 적용하지 않으므로 영향이 커진다. 코드를 읽어 판단했고 실행해 보지는 않았다 | "제"가 없을 때는 뒤에 `N교대`나 `원`이 오는 경우를 제외하고, 그 질문을 `RetrievalServiceTest`의 조항 번호 사례에 더한다 |
| R-3 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/chat/dto/RetrievedContext.java:6` | 예산 때문에 빠진 청크가 있었는지 결과로 알 수 없다. `ai/rag/01-query.md` 5절은 필수 근거가 잘리면 유보하라고 한다. 예외 청크가 빠진 채 답하면 틀린 답이 될 수 있다. ①의 수용 기준에는 없는 내용이라 지금의 결함은 아니다 | 2단계에서 빠진 핵심·예외 청크의 유무를 결과에 담고, 유보 조건을 정한다 |

## 5. 규칙

- 의존 방향(`chat → board, search, ai`), port 경계, 트랜잭션 밖의 외부 호출, 생성자 주입, 한글 주석을 지킨다.
- `injection/01-constructor.md`의 `@Value` 문장은 2단계에서 고치기로 한 알려진 상태라 지적하지 않았다.
- 디자인 채택안: 없음(`design: none`).
