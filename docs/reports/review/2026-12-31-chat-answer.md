# 리뷰: 채팅 답변(②) 최종본 (2026-12-31)

- 대상: `develop-chat-answer` `81db4c991f9bbf0e9a9427fcc0c2b8213049653b` (코드 기준 `30afc5d`), 기준 `develop` `ab77b44`
- 범위: `git diff develop...develop-chat-answer`의 backend 코드·설정·테스트·시험 도구, `docs/project` 변경, 시험 결과(`final-2`, `tuning-15`)
- 상태 확인: 시작과 끝 모두 `git rev-parse develop-chat-answer` = 지시서 커밋. `git status --porcelain`에는 추적하지 않는 `docs/artifacts/design/post-delete/` 시안 파일 3개만 있고 코드 변경은 없다. `30afc5d..81db4c9`는 `docs/reports/pl/` 파일 7개만 바꿨다(`policy-chat-backend` 변경 없음)

## 결론

**필수 지적 없음. 병합해도 된다.** 권장 지적은 4건이다.

## 검증 증거 재사용

- 코드가 `30afc5d` 이후 바뀌지 않아 PL의 통합 빌드 증거를 그대로 썼다. `policy-chat-backend/build/test-results/test`의 XML 64개를 합산한 결과 1074건, 건너뜀 9, 실패 0, 오류 0으로 보고와 같다(`ChatStreamApiTest` XML 시각 22:18).
- 시험 결과의 해시를 다시 맞춰 봤다. `final-2/manifest.json`의 `questions` 값은 `questions-final-2.json`의 sha256과 같고, `regulations` 값은 `regulations.json`과 같다. `tuning-15`의 `questions` 값은 `questions-tuning.json`과 같다. 두 실행의 `source` 해시도 같다.
- 빌드와 시험은 다시 실행하지 않았다(재현이 필요한 누락이나 환경 차이가 없다).

## 집중 항목

### 1. 연결 끊김을 서버 오류로 기록하지 않게 한 공통 오류 처리 — 적합(SSE 경로)

- `GlobalExceptionHandler`가 `AsyncRequestNotUsableException`을 응답과 로그 없이 받는다. 이 핸들러가 없으면 `Exception` 전체를 받는 핸들러가 `INTERNAL_ERROR` ERROR 로그를 남긴다.
- `ChatStreamService`는 전송이 실패하면 로그 없이 연결을 닫고 작업을 취소한다. `fail`은 이미 닫힌 연결이나 종료 중에는 아무것도 남기지 않으므로 interrupt로 생긴 `CANCELLED`·연결 실패 예외도 기록되지 않는다.
- `CHAT_BUSY`는 `isRoutineRejection`으로 WARN만 남기고 stack trace를 뺀다. 이것은 규칙 문서 4.4와 같다.
- 테스트: `interruptsAnswerWhenClientDisconnectsAndStartsTheNext`가 `problems()`(ERROR 전체, 프로젝트 WARN)가 비었는지 확인한다. PL의 로컬 compose 확인에서도 연결을 끊은 뒤 `ERROR`가 0건이었다.
- 한계(권장 R1): 동기 요청인 `GET /api/chat/posts/{postId}/files/{fileId}`에서 클라이언트가 끊으면 Tomcat이 `ClientAbortException`(IOException)을 던진다. 이 예외는 `AsyncRequestNotUsableException`이 아니어서 `handleOther`가 받아 `INTERNAL_ERROR` ERROR로 남길 것으로 본다. Spring 7.1의 `DisconnectedClientHelper`는 resolver 자체 로그에만 쓰이고, 사용자가 정의한 `@ExceptionHandler(Exception.class)`보다 앞서 거르지 않는다. PDF 보기 화면은 받던 요청을 자주 끊는다. 재현은 하지 않았다.

### 2. 느린 연결에서의 ping 지연 — 구조적 한계는 있으나 실제 위험은 낮다(권장 R2)

- `ChatPinger`는 스레드 하나(`chat-ping`)로 모든 연결의 ping을 보낸다. `ChatStream.send`는 연결 잠금을 쥔 채 `emitter.send`(블로킹 쓰기)를 부른다.
- 한 연결의 쓰기가 막히면 그 동안 다른 모든 연결의 ping이 멈춘다. 그러면 끊김을 늦게 알아채고 프록시의 유휴 시간 제한에 걸릴 수 있다. 같은 연결의 작업 스레드도 `finish`에서 잠금을 기다리며 대기열 자리를 잡고 있게 된다. 종료할 때 `streams.forEach(ChatStream::complete)`도 같은 잠금을 기다린다. 막히는 시간의 상한은 Tomcat의 쓰기 제한 시간이다.
- 실제로 막히려면 커널 송신 버퍼가 차야 한다. ping은 몇 바이트이고 `result`도 수 KB라서, 클라이언트가 읽지 않으면서 연결을 오래 유지하는 특수한 경우에만 생긴다. nginx를 거치면 nginx가 먼저 읽는다. 그래서 필수로 보지 않는다.
- 끊김을 알아채는 시간: 끊긴 뒤 첫 쓰기는 커널 버퍼에 들어가 성공할 수 있어 3~6초 걸린다. 이는 계약("다음 ping 때 알아챈다")의 범위 안이다.

### 3. Ollama 버전에 따라 `format`이 무시될 때 — 추측 답변 경로 없음

- `CitationValidator.parse`는 엄격하다. 뒤에 덧붙은 글과 중복 키를 거절하고, 키가 정확히 6개여야 하며, 타입도 검사한다. `result` enum은 `NEEDS_CONFIRMATION`을 제외한다. 마크다운 응답은 파싱에 실패해 `NO_EVIDENCE`가 된다. `done_reason != stop`도 `NO_EVIDENCE`다.
- 파싱에 성공해도 인용 원문 대조, 숫자 대조, 용어 비교(TermComparator), 응답 직전 활성 글·시행일 재확인을 모두 통과해야 `ANSWERED`가 된다. 모델 출력이 답으로 나가는 다른 경로는 없다. `tuning-14`(0.31.1)에서 75건이 모두 `CODE_CHECK` 유보로 끝난 결과와도 맞는다.
- 한계(권장 R3): 이 상황이 운영에서 생기면 모든 답이 조용히 `NO_EVIDENCE`가 되고 서버 로그에는 아무 신호가 없다. 검증 실패 사유(형식 위반, 잘림 등)를 본문 없이 requestId와 함께 WARN이나 메트릭으로 남겨야 버전 문제를 알아챌 수 있다. 보고서 3절의 `OLLAMA_PINNED_TAG` 고정 후속과 함께 처리하기를 권한다.

### 4. 추측 금지 규칙(유보·확인·sourceOnly)의 코드 경로 — 결정 D-35·D-38, `01-query.md` 7·8절과 일치

- 점수 하한: `hasEvidence`가 확인한다. 고른 청크는 하한을 적용하지 않고, 조항 번호가 일치하면 통과시키며, 필수 근거가 잘리면 유보한다.
- 모델 판정 `NO_EVIDENCE`와 모델이 낸 `NEEDS_CONFIRMATION`은 유보한다. 고른 요청에서 다시 되묻기를 내도 유보한다.
- 용어 비교 결과는 `INVALID`이면 유보, `NOT_FOUND`이면 제목으로 확인, `DIFFERENT`이면 문서 용어로 확인이다. 되묻기에서 고른 요청이면 다시 확인하지 않고 원문을 보인다.
- `sourceOnly`: 검색과 모델 호출 없이 고정 문구와 원문만 보이며, 활성 글과 시행일을 다시 확인한다. 클라이언트가 임의의 청크에 `sourceOnly=true`를 보내도 발행 중인 청크의 원문만 보이므로 보안 문서 1절의 알려진 한계 안이다.
- `ChatAnswerResponse`의 compact 생성자는 상태와 맞지 않는 조합을 아예 만들지 못하게 막는다.
- `compared`의 `orElseThrow()`(고른 청크)는 고른 핵심 청크가 빠지면 `essentialDropped`로 먼저 유보되므로 실제로는 도달하지 않는다.

### 5. 로그에 질문·본문이 남지 않는지 — 적합

- `chat`에서 로그는 `ChatStreamService` 두 줄(requestId, 코드)뿐이다.
- 예외 message에도 본문이 들어가지 않는다. `ChatModelException`은 HTTP 상태와 클래스 이름만 쓰고 본문은 읽지 않는다. 파싱 예외는 버린다. `SearchException`은 status와 type만 쓰고 cause를 넘기지 않는다. `EmbeddingException`도 본문을 넣지 않는다. 4xx는 클래스 이름만 남는다.
- `ChatAnswerResponse`의 형식 위반 message에도 값을 넣지 않는다.
- 테스트(`logs.text()`의 질문 문자열 부재)와 PL의 로컬 로그 검색(0건)도 확인했다.

### 6. 시험 도구가 결과를 본 뒤 바뀌지 않았는지 — 적합

- `e84a9b7..30afc5d`에서 바뀐 코드는 `questions-final-2.json` 추가뿐이다. 이 파일은 `c34c08a` 이후 바뀌지 않았다.
- `final-2`는 `30afc5d`에서 실행했고 HEAD의 코드도 `30afc5d`다. manifest 해시도 현재 파일과 같다.
- 채점 변경(`143a30d`, 맞는 규정으로 확인한 것을 합격으로 세기)은 `final-2` 전의 일이고 인계 문서 6절의 기준과 같다.
- `final-2` summary는 6절의 합격 기준을 모두 만족한다. 있는 질문 20/20, 틀린 답 0, 용어가 다른 질문에 바로 답함 0, 없는·관계없는 질문의 답 0, 갈래 임의 답 0, 고른 뒤 다시 묻기 0이다.

## 지적

| # | 심각도 | 파일:줄 | 문제 | 수정점 |
|---|---|---|---|---|
| R1 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/global/error/handler/GlobalExceptionHandler.java:58` | 끊김 처리가 비동기(`AsyncRequestNotUsableException`)에만 있다. 채팅 파일 조회처럼 동기 응답 중에 클라이언트가 끊으면 `ClientAbortException`이 `handleOther`로 가 `INTERNAL_ERROR` ERROR가 남는다(추정, 재현하지 않음) | `handleOther`에서 `DisconnectedClientHelper.isClientDisconnectedException(e)`면 로그 없이 끝내거나 DEBUG로 남긴다. 파일 조회 끊김 테스트를 더한다. 규칙 문서 `exception/01-exception.md` 4절에 "끊긴 연결은 기록하지 않는다"를 적는다 |
| R2 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/chat/service/ChatPinger.java:26`, `ChatStreamService.java:133` | 공유 ping 스레드 하나가 연결 잠금을 쥔 채 블로킹 쓰기를 한다. 한 연결의 쓰기가 막히면 모든 연결의 ping과 그 연결의 작업 스레드(대기열 자리), 종료 처리가 함께 멈춘다 | 지금은 위험이 낮아 기록만 해 둔다. 부하 시험(capacity 3절) 때 확인하거나, Tomcat 쓰기 제한 시간을 짧게 명시한다. ping을 비동기로 보내거나 연결별로 분리하는 방안도 있다. `ChatPinger` 스케줄러는 종료 시 `shutdownNow` 하기를 권한다(현재는 daemon이라 남는다) |
| R3 | 권장 | `policy-chat-backend/src/main/java/com/easypolicy/chat/service/CitationValidator.java:55` | 형식 위반, 잘림, 인용 불일치가 아무 신호 없이 `NO_EVIDENCE`가 된다. Ollama 버전 차이로 `format`이 무시돼 모든 답이 유보돼도 운영에서 알 수 없다 | 검증 실패 사유 코드(본문 없이)를 requestId와 함께 WARN이나 메트릭으로 남긴다. `OLLAMA_PINNED_TAG` 고정과 배포 전 `OllamaChatLiveTest` 실행을 배포 문서에 올리는 후속(CTO 제안)과 함께 진행한다 |
| R4 | 권장 | `policy-chat-backend/.claude/rules/config/01-properties.md` (3.2절, 7절) | 인계 문서 8절에 적힌 대로 "`queue`는 아직 없다"와 `new ChatProperties(4000)` 예시가 코드와 다르다 | ② 병합 뒤 CTO 제안으로 고친다(이미 후속에 있다) |

## 그 밖에 확인한 것

- 아키텍처: `chat → board, post, search, ai` 방향을 지킨다. `ai/port`는 Spring AI 타입을 드러내지 않는다. Bean은 직접 등록한다(`ChatModelConfig`). 설정은 Properties record와 프로파일별 yml에 두고 `@Value`를 쓰지 않는다. Lombok은 `@RequiredArgsConstructor`만 쓴다.
- 계약: SSE 이벤트·헤더(`no-store`, `X-Accel-Buffering`), 스트림 전 오류는 HTTP+JSON(`Accept`가 `text/event-stream`뿐이어도 JSON으로 응답), 오류 코드와 상태, CORS 범위(D-37)가 `01-api-contract.md` 4·5절과 같다.
- 대기열: 자리를 정확히 한 번 반환하는지(취소, 만료, 실행 종료의 경쟁) 확인했다. `ThreadPoolExecutor`가 다음 작업 전에 interrupt 상태를 지우므로 앞 작업의 interrupt가 다음 작업으로 새지 않는다.
- 코드 언어: 식별자는 영어, 주석과 Javadoc은 한글이다. service public 메서드와 port에 Javadoc이 있다.
- 디자인: 이 작업(②)은 API·답변이고 채팅 화면(③)은 범위 밖이라 `design-match`는 `na`다.
