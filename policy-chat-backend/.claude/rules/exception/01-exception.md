---
paths:
  - "src/main/java/**/*.java"
---

# 예외 구조와 처리

## 1. 구조

```text
RuntimeException
└─ BaseException (abstract, ExceptionCode 보유)
   └─ ApplicationException   # 업무 규칙 위반, 결과 없음
```

| 위치 | 내용 |
|---|---|
| `global/error/code/` | `ExceptionCode`(interface), `SystemExceptionCode`(enum) |
| `global/error/exception/` | `BaseException`, `ApplicationException` |
| `global/error/handler/` | `GlobalExceptionHandler` |
| `<domain>/code/` | 도메인 예외 enum(`PostExceptionCode` 등) |

인증을 도입하면 `AuthException`을 추가한다. `java.lang.SecurityException`과 겹치는 이름은 쓰지 않는다.

## 2. 규칙
1. 차이는 예외 클래스가 아니라 전달하는 enum으로 표현한다. 코드마다 예외 클래스를 만들지 않는다.
2. 원인 예외가 있으면 cause로 넘긴다.
3. enum은 `HttpStatus`, `code`, `message`를 가진다.
4. `code`는 전체에서 고유하고 배포 후 바꾸지 않는다. 공통은 `<REASON>`, 도메인은 `<DOMAIN>_<REASON>`이다.
5. `message`는 화면에 그대로 보여줄 수 있는 한국어 문장이다. SQL·클래스명·규정 본문을 넣지 않는다.

```java
public enum PostExceptionCode implements ExceptionCode {
    POST_NOT_FOUND(HttpStatus.NOT_FOUND, "POST_NOT_FOUND", "게시글을 찾을 수 없습니다."),
    POST_NOT_DRAFT(HttpStatus.CONFLICT, "POST_NOT_DRAFT", "작성 중인 게시글만 수정하거나 승인할 수 있습니다.");
    // 필드, 생성자, getter ...
}
```

위 코드는 예시다. 실제 목록은 API를 구현할 때 확정해 [API 계약](../../../../docs/project/backend/01-api-contract.md)에 적는다.

## 3. HTTP 상태

| 상황 | 상태 |
|---|---|
| 입력값·형식 오류 | 400 |
| 단건 결과 없음 | 404 |
| 사용자 API의 수정·삭제 대상 없음(영향 행 0건 포함). `<DOMAIN>_UPDATE_FAILED`, `<DOMAIN>_DELETE_FAILED` ([Repository](../persistence/01-repository.md) 6절) | 404 |
| 현재 상태와 충돌(중복 발행, DRAFT 아님, 동시 편집) | 409 |
| 과부하, 외부 시스템 연결 실패 | 503 |
| 외부 시스템 제한 시간 초과 | 504 |
| 서버 오류 | 500 |

근거 없음(`NO_EVIDENCE`), 상충(`CONFLICT`), 되묻기(`NEEDS_CLARIFICATION`), 확인(`NEEDS_CONFIRMATION`)은 오류가 아니라 답변 본문의 `status` 값이다.

## 4. 처리
1. `GlobalExceptionHandler` 한 곳에서 `FailResponse`로 바꾼다. Controller에 try-catch를 두지 않는다.
2. 검증 실패는 400 `INVALID_INPUT` + 필드별 `details`다. 타입 변환 실패의 문구는 "형식이 올바르지 않습니다."로 고정한다.
3. 예상하지 못한 예외는 500 `INTERNAL_ERROR`와 고정 문구로 응답한다. 내부 예외 message를 노출하지 않는다.
4. 로그는 핸들러에서 한 번만 남긴다: 5xx는 ERROR(stack trace), 404는 INFO, 나머지 4xx는 WARN. 단, 혼잡(`CHAT_BUSY`)은 정상적인 거절이므로 WARN이고 stack trace를 남기지 않는다.
5. 단건 없음은 404, 목록 0건은 200과 빈 목록이다.
6. Worker의 오류는 이 핸들러를 거치지 않는다. Job에 실패를 기록한다([연동](../integration/01-external-port.md)).
7. SSE를 연 뒤의 오류는 이 핸들러를 거치지 않는다. `chat`이 같은 코드의 `FailResponse`를 `error` 이벤트로 보내고 같은 기준으로 로그를 남긴다.
