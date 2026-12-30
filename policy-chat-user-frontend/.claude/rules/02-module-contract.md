# 공통 모듈 계약

다른 사이트가 의존하는 이름과 동작이다. 바꾸면 모듈을 넣은 사이트의 CSS와 코드도 고쳐야 한다. CSS 전체와 놓는 위치는 사이트가 바꿀 수 있다.

## 1. 넣는 방법

```html
<link rel="stylesheet" href="/ai-chat.css">
<div id="ai-chat"></div>
<script src="/ai-chat.js"></script>
<script>
  const chat = AiChat.mount('#ai-chat', { apiUrl: 'http://localhost:8080' });
</script>
```

| 항목 | 내용 |
|---|---|
| `mount(target, options)` | `target`은 선택자나 요소이며 비어 있어야 한다. 없거나 이미 mount했으면 오류를 던진다 |
| `options.apiUrl` | 필수. backend 주소. 같은 주소에서 `/api/chat`을 넘겨 주면 빈 문자열 |
| `options.examples` | 선택. 첫 화면에 보일 예시 질문 목록. 없으면 보이지 않는다 |
| 반환값 `destroy()` | 요청을 끊고, 이벤트와 타이머를 정리하고, `target`을 비운다. 두 번 불러도 된다 |

- React와 Next는 `src/react/AiChat`을 쓴다. 항상 빈 `div` 하나만 그리고 `useEffect`에서 `mount`, 정리 함수에서 `destroy`를 부른다. `apiUrl`이 바뀔 때만 다시 mount한다. Next를 위해 `'use client'`를 넣는다.
- 모듈은 import할 때 `document`나 `window`를 쓰지 않는다. 서버 렌더링에서 import해도 오류가 나지 않게 한다.
- 기본 CSS는 JS에 넣지 않고 따로 불러온다. 다른 CSS로 바꿀 수 있다. 선택자는 모두 `.ai-chat-`으로 시작한다.
- 모듈 안에서는 id를 쓰지 않는다. 한 페이지에 두 개를 놓으면 대화와 진행 상태가 서로 독립이다.

## 2. HTML 구조

```html
<section class="ai-chat-root" data-status="idle">
  <div class="ai-chat-messages">
    <div class="ai-chat-start">안내 <button class="ai-chat-example">예시 질문</button></div>
    <article class="ai-chat-turn" data-status="answered">
      <div class="ai-chat-question">질문 <span class="ai-chat-selected">고른 항목</span></div>
      <div class="ai-chat-response"><!-- 3절 --></div>
    </article>
  </div>
  <form class="ai-chat-form">
    <textarea class="ai-chat-input" aria-label="질문"></textarea>
    <button class="ai-chat-send" type="submit">보내기</button>
    <div class="ai-chat-hint">안내</div>
  </form>
</section>
```

`ai-chat-root`의 `data-status`는 `idle`이나 `loading`이다. `loading`이면 보내기 버튼 자리에 취소 버튼(`ai-chat-cancel`)이 들어간다. `ai-chat-start`는 첫 질문을 보내면 지운다.

## 3. 응답 영역

| `ai-chat-turn`의 `data-status` | 조건 | 들어가는 요소 |
|---|---|---|
| `queued`, `generating`, `verifying` | 보낸 직후와 SSE `progress` | `ai-chat-progress` |
| `answered` | `ANSWERED` | `ai-chat-answer`, `ai-chat-source` 1개 이상, `ai-chat-notice`(원문 확인 안내) |
| `no-evidence` | `NO_EVIDENCE` | `ai-chat-message` |
| `conflict` | `CONFLICT` | `ai-chat-message`, `ai-chat-source` 2개 이상 |
| `needs-clarification` | `NEEDS_CLARIFICATION` | `ai-chat-message`, `ai-chat-choice` 버튼 2~4개 |
| `needs-confirmation` | `NEEDS_CONFIRMATION` | `ai-chat-message`, `ai-chat-choice` 버튼 1~4개 |
| `selection-expired` | `CHAT_SELECTION_EXPIRED` | `ai-chat-message`, `ai-chat-retry` |
| `busy` | `CHAT_BUSY` | `ai-chat-message`, `ai-chat-retry` |
| `timeout` | `CHAT_TIMEOUT` | `ai-chat-message`, `ai-chat-retry` |
| `error` | 그 밖의 오류 코드, 연결 실패, 결과 없이 끝난 응답 | `ai-chat-message`, `ai-chat-retry` |
| `cancelled` | 사용자가 취소 | `ai-chat-message`, `ai-chat-retry` |

`ai-chat-message`는 API의 `message`를 그대로 보인다. 취소와 연결 실패의 문구만 모듈이 정한다.

```html
<div class="ai-chat-progress" role="status">
  <span class="ai-chat-step" data-step="queued" aria-current="step">대기</span>  <!-- generating, verifying도 같다 -->
  <span class="ai-chat-elapsed">지난 시간</span>
  <button class="ai-chat-cancel" type="button">취소</button>
</div>

<div class="ai-chat-source" data-source="pdf">  <!-- 직접 작성한 청크는 manual -->
  <div class="ai-chat-source-title">상위 분류 > 제목</div>
  <div class="ai-chat-source-meta">조항 번호 · 쪽 · 시행일</div>
  <blockquote class="ai-chat-quote">근거 문장</blockquote>  <!-- pdf: quotes마다 하나 -->
  <div class="ai-chat-content">본문 <mark class="ai-chat-mark">근거 문장</mark></div>  <!-- manual -->
  <div class="ai-chat-file">원본 N쪽을 확인하세요 <a class="ai-chat-file-link">열기</a></div>  <!-- pdf: files마다 하나 -->
</div>
```

## 4. 이벤트

| 동작 | 처리 |
|---|---|
| 보내기, Enter | 앞뒤 공백을 뺀 1~500자면 보낸다. Shift+Enter는 줄바꿈이고, 한글 조합 중의 Enter는 무시한다 |
| 진행 중 | 입력, 예시, 선택지, 다시 보내기를 막는다 |
| 취소 | 요청을 끊고 `cancelled`로 바꾼다 |
| 예시 질문 | 입력창에 채우기만 한다 |
| 선택지 | 원래 질문과 고른 선택지의 `postId`, `chunkId`, `sourceOnly`를 새 질문으로 바로 보낸다. 그 선택지는 모두 막고 고른 버튼에 `aria-pressed="true"`를 넣는다 |
| 다시 보내기 | 같은 요청을 새 질문으로 보낸다. `selection-expired`에서는 고른 청크를 빼고 보낸다 |
