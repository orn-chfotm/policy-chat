# 채팅 검색(①)과 설정 객체화 통합 보고 (chat-search)

- task: `chat-search` / 통합 브랜치: `develop-chat-search` (`develop` 17368db에서 생성) / design: `none`
- 기준: [기획](../pm/2026-12-28-chat-query.md) 5절 ①, 사용자 추가 결정(2026-12-28, 메인 세션 전달. 2절)
- 검증한 코드 커밋: `4ed6d2e`. 그 뒤에는 이 보고서만 더했다
- 상태: 최종본. Reviewer 리뷰 대기

## 1. 작업 분리와 진행

| 담당 | 범위 | 커밋 | hook 판정 |
|---|---|---|---|
| PA1 (`test` → `implement`) | 검색, RRF, 관련 청크, 토큰 예산 | 테스트 `eaa16ea`, `3d90090`, `aa66601` / 구현 `e0f4349`, `8203b86` → 병합 `6f8797a` | ✅ 18:13:59 |
| PA2 (`test` → `implement`, 설정값 검사는 `integrated`) | 설정 객체화 | 테스트 `c3d4ffc`, `73f6627`, `61d8941` / 구현 `a500b71`, `78f18b9` → 병합 `dfeb4b1` | ✅ 18:10:23 |
| PA3 (`none`) | `ChatProperties` 검사 전환, 서식 | `4ed6d2e` (fast-forward) | ✅ 18:30:04 |

- 병합 충돌은 없었다. 보호 경로, Flyway, `build.gradle.kts`는 바뀌지 않았다(`git diff`로 확인). 새 라이브러리도 없다.
- PA 브랜치, worktree, `worktree-agent-*` 브랜치는 모두 지웠다.

### 테스트 사전 검토 (PL, 구현 전)

| 항목 | PA1 | PA2 |
|---|---|---|
| ① 실패 원인 | `eaa16ea` 83건 중 62건 단언 실패, 오류 0. `aa66601` 58건 중 8건 단언 실패 | `c3d4ffc` 18건 중 3건 단언 실패. 15건은 기존 코드에서 통과하는 동작 보존 테스트 |
| ② 커밋 구성 | 테스트와 최소 골격. `aa66601`은 테스트만 | 테스트, record, 새 생성자 |
| ③ 수용 기준 대응 | S-1~S-8 | 간격, 끄기, 기본값, 값 묶기 |
| ④ 필수 대상 | RRF 중복·동점·한쪽 결과, 활성 글이 아닌 청크, 직접 작성한 쿼리 | 해당 없음(동작 보존) |
| ⑤ 응답 형식 | API 없음. 오류 구분은 기존 `SearchPort` 계약 | 해당 없음 |
| ⑥ 기대값 | 손 계산 값과 대조. **아래 1건을 놓쳤다** | 실제 yml 값과 대조 |

- 확인한 커밋 뒤의 테스트 변경은 PA2의 설정값 검사 추가(`73f6627`, `61d8941`)뿐이다. 이 부분은 필수 리뷰 대상이 아니어서 `integrated`로 했다. red는 34건 중 18건이었다.

### 테스트 보완과 중단

- 보완 1회(`3d90090`): PL 지시서에 예산에서 빠진 핵심 청크의 처리가 없어 규칙을 정하고 테스트를 더했다.
- 추가 보완 1회(`aa66601`, **사용자 승인**): 위 보완 테스트 한 건의 기대값이 `[20, 30]`으로 틀렸다. 10은 30의 부모라 S-5에 따라 `[10, 20, 30]`이 맞다. PL이 검토에서 놓쳤고, 구현 뒤 드러나 작업을 멈추고 결정을 받았다. 같은 커밋에서 토큰 계산과 환경별 예산 결정에 맞춰 예산 테스트를 고쳤다.
- 구현 자동 수정은 쓰지 않았다.
- PA1은 구현 중 사용량 한도로 멈췄다. 남은 미커밋 변경은 검증하려고 필터를 뺀 한 줄이었고, 승인을 받아 되돌렸다.

## 2. 사용자 추가 결정의 반영

| 결정 | 결과 |
|---|---|
| 예산을 설정으로 분리하고 환경마다 다르게 | `easy-policy.chat.context-tokens`: 로컬 2500, 운영 4000. 공통 yml에는 없다 |
| 1토큰 = 1.5자 | `ContextBuilder`의 상수. 환경마다 다를 이유가 없다. 청크마다 올림한다 |
| `@Value` 대신 설정 객체를 공유 | `src/main/java`의 `@Value` 0건 |
| 검사는 `@Validated`, 등록은 `@EnableConfigurationProperties` | `ChatProperties`, `ParsingProperties`, `StorageProperties`. 생성자 검사는 없다 |

### 설정 record와 yml (규칙 문서의 예시용)

`policy-chat-backend/src/main/` 아래의 경로다.

| 접두사 | record | 검사 |
|---|---|---|
| `easy-policy.chat` | `java/com/easypolicy/chat/service/ChatProperties.java` | 있음 |
| `easy-policy.parsing` | `java/com/easypolicy/parsing/extract/ParsingProperties.java` | 있음 |
| `easy-policy.storage` | `java/com/easypolicy/post/service/StorageProperties.java` | 있음 |
| `easy-policy.indexing` | `java/com/easypolicy/indexing/service/IndexingProperties.java` | 없음(범위 밖) |
| `easy-policy.ai.embedding` | `java/com/easypolicy/ai/adapter/EmbeddingProperties.java` | 없음(범위 밖) |

- yml: `resources/application.yml`, `application-local.yml`, `application-prod.yml`
- 설정 간격으로 스케줄을 등록하는 예: `indexing/service/IndexingScheduler.java`, `parsing/service/ParseWorker.java`

`grep "easy-policy\."`의 결과는 위 record의 접두사 선언 5곳과 `OllamaEmbeddingAdapter.java:107`의 오류 문구 1곳이다. 문구는 운영자에게 고칠 키를 알리는 안내라 남겼다.

### 동작이 달라진 점

- `IndexingScheduler` Bean은 색인을 꺼도 만들어진다. 작업은 등록하지 않는다. `@ConditionalOnProperty`는 없앴다.
- 스케줄 실행 지표 `tasks.scheduled.execution`이 더는 남지 않는다. 지금은 이 지표를 공개하는 설정이 없어 코드를 더하지 않았다. Prometheus로 스케줄 실행을 보려면 추가해야 한다.
- 종료할 때의 취소, interrupt, 예외 뒤 다음 실행은 Spring 소스를 읽어 지금과 같다고 판단했다. 실제 종료로 확인하지는 않았다.

## 3. 수용 기준

| # | 결과 | 근거(테스트 클래스) |
|---|---|---|
| S-1 | 충족 | `ElasticsearchHybridSearchTest`, `RetrievalIntegrationTest`: 더 가까운 비활성 청크 130개가 있어도 두 검색이 활성 청크를 찾는다. `RetrievalServiceTest`: 활성 글이 없으면 임베딩과 검색을 부르지 않는다 |
| S-2 | 충족 | `RetrievalIntegrationTest`(실제 `active_post_id`), `BoardActivePostTest` |
| S-3 | 충족 | `ElasticsearchHybridSearchTest`(두 검색과 관련 청크의 시행일 경계), `RetrievalServiceTest`(서울 날짜) |
| S-4 | 충족 | `RankFusionTest`, `ElasticsearchHybridSearchTest`(다시 색인해도 같은 순서) |
| S-5 | 충족 | `ElasticsearchHybridSearchTest`, `ContextBuilderTest` |
| S-6 | 충족 | `RetrievalIntegrationTest`, `ElasticsearchHybridSearchTest`. 실제 데이터에서도 ES의 `_score`와 같다(4절) |
| S-7 | 충족 | `ContextBuilderTest` |
| S-8 | 충족 | `ElasticsearchHybridSearchFailureTest`, `RetrievalServiceTest` |

### 필터를 뺐을 때 테스트가 실패하는지

| 뺀 조건 | 결과 |
|---|---|
| kNN의 활성 글 조건 | 19건 중 3건 실패(비활성 글 청크가 나옴) |
| BM25의 활성 글 조건 | 19건 중 3건 실패(비활성 글 청크가 나옴) |
| 관련 청크 조회의 활성 글·시행일 조건 | 시행일과 범위 밖 글 테스트 실패(시행 전·종료된 청크와 다른 글이 나옴) |

앞의 두 건은 PA1이, 마지막은 중단된 PA1 실행의 결과 파일로 PL이 확인했다. 뺀 조건은 모두 되돌렸다.

## 4. 통합 검증

| 명령 (`policy-chat-backend`) | 커밋 | 실행 | 결과 |
|---|---|---|---|
| `./gradlew build --console=plain` | `4ed6d2e` | PA3, 18:18~18:27 | 종료 코드 0. 404건, 실패 0, 오류 0, 건너뜀 5(`OllamaEmbeddingLiveTest` 4, `RetrievalLiveTest` 1) |
| 아래 로컬 검색 명령 | `6f8797a`, `4ed6d2e` | PL, 18:16과 18:31 | 종료 코드 0. 질문 3개 |

- 전체 빌드는 PL이 다시 실행하지 않았다. fast-forward로 병합해 커밋이 같고, 깨끗한 작업 트리와 같은 PC에서 나온 결과라 재사용했다. PL이 로그와 결과 파일의 집계를 확인했다.
- 로컬 검색은 읽기만 했다. DB 세션이 읽기 전용이고 Flyway·스케줄러·Worker가 없음을 테스트가 먼저 확인한다. ES 문서 수는 실행 전후 모두 59개다. Compose는 건드리지 않았다.
- 벡터 1위 점수는 ES에 직접 보낸 kNN 검색의 `_score`와 질문 3개 모두 같았다.
- 바뀐 backend 전체를 로컬 Compose로 띄우는 확인은 하지 않았다. 사용자의 데이터가 있어 다시 빌드할 수 없었다. 이번에 더한 API는 없다.

### 실제 데이터로 검색하는 명령

UTF-8 파일에 질문을 한 줄에 하나씩 적고 Git Bash에서 실행한다. 로컬 Compose와 Ollama가 켜져 있어야 한다.

```bash
cd /d/project/easy-policy-chat/policy-chat-backend
set -a; . ../.env; set +a
RETRIEVAL_LIVE_QUESTIONS="C:/경로/questions.txt" ./gradlew test --rerun --tests "com.easypolicy.chat.service.RetrievalLiveTest"
cat build/retrieval-live/result.txt
```

- 결과에 질문, 벡터 1위 점수, 상위 5개의 제목·조항 번호·쪽·벡터 점수, 관련 청크가 나온다. 본문은 없다.
- 순위는 BM25와 벡터를 합친 순서라 벡터 점수 순서와 다를 수 있다.
- `build/`는 git에서 제외된다. 비공개 문서의 제목이 들어 있으니 다른 곳에 옮기지 않는다. `--rerun`이 없으면 이전 결과를 다시 쓸 수 있다.

## 5. 정한 값과 ②에서 볼 것

| 값 | 근거 |
|---|---|
| 조항 번호 가중치 10 | 조항 번호가 맞은 청크를 앞세우려는 값. 실제 규정으로 조정하지 않았다 |
| 관련 청크 상한 1000 | 핵심 청크 5개의 관련 청크를 넉넉히 담는 값. 측정하지 않았다 |
| 관련 청크의 범위 | 관리자가 연결한 청크, 부모 자신, 자식 중 표·예외·공통, 같은 부모의 공통. 한 단계만 |
| 예산을 넘는 핵심 청크 | 그 청크와 뒤 순위를 모두 뺀다. 남은 핵심 청크와 연결돼 있으면 관련 청크로는 들어갈 수 있다 |

- **점수 하한만으로는 관계없는 질문을 막지 못한다.** "오늘 날씨 어때?"의 1위 점수가 0.707로, 문서에 있는 질문의 최저값 0.699보다 높다.
- 하한은 `RetrievedContext.topVectorScore`로 판정한다. 벡터 1위 청크가 상위 5개에 들지 못할 수 있어 청크 점수의 최댓값을 쓰면 안 된다.
- 토큰 수는 어림값이다. 지어낸 표 166자는 `qwen3.5:4b`에서 132토큰인데 111토큰으로 센다. 프롬프트의 토큰은 세지 않으므로 `num_ctx`에 여유가 필요하다.
- 1위 청크가 예산을 넘으면 `chunks`가 비고 `topVectorScore`만 남는다. ②에서 유보로 처리한다. 예산 때문에 빠진 관련 청크(예외 등)가 있었는지는 결과에 표시하지 않는다.
- 관계는 저장된 방향으로만 따라간다. 예외 청크가 핵심으로 잡혀도 그 예외를 연결한 본문 청크는 이 관계로 찾지 않는다.
- 조항 번호는 `제N조`, `제N조의M` 형식으로 저장된 것만 일치한다. 관리자가 `12`처럼 입력한 값은 가중치를 받지 못한다.
- 검색 오류의 API 오류 코드는 ②에서 정한다. 지금은 `SearchException`, `EmbeddingException`을 그대로 던진다.

## 6. 리뷰에서 볼 부분

- 필수 리뷰 대상: 검색 범위(`ElasticsearchSearchAdapter`의 `scopeFilters`, `searchHybrid`, `findRelated`), 색인 Job(`IndexingScheduler`)
- `ParseWorker`와 `IndexingScheduler`의 스케줄 등록 방식 변경이 종료와 재시도에 영향을 주지 않는지
- `RetrievalLiveTest`가 사용자 데이터를 바꿀 수 없는지

## 7. 사용자 검수 항목

- 4절의 명령으로 실제 질문의 상위 5개가 맞는 쪽인지 확인

## 8. 시간 (KST, 2026-12-28)

| 구간 | 시각 |
|---|---|
| 브랜치 생성 | 14:48 |
| PA1 테스트 / 보완 / 구현 | 시작 미측정~15:10 / 15:12~15:18 / 15:19~중단 |
| 사용량 한도 대기 | 중단 시각 미측정(마지막 실행 결과 15:45)~17:01 |
| PL 전체 빌드로 실패 1건 확인 | 17:02~17:18 |
| 사용자 결정 대기 | 약 17:20~17:27 |
| PA1 추가 보완 / 구현 마무리 | 17:28~17:37 / 17:38~18:13 |
| PA2 테스트 / 구현 | 17:29~17:44 / 17:45~18:10 |
| PA3 | 18:16 무렵~18:30 |

- PA 호출은 8회다(PA1 5회, PA2 2회, PA3 1회). 같은 세션을 이어서 쓸 수 없어 단계마다 새로 호출했다. 보고 복구 호출은 없었다.
- PA1의 17:51 "보완 요구"는 백그라운드 빌드를 기다리며 멈췄을 때 남은 기록이고, 같은 실행이 18:13에 성공으로 끝났다.
