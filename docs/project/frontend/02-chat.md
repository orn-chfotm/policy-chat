# 채팅 (테스트용)

> 근거: 기술서 v6.0 §23, §27 · 변경: [overview/03-decisions](../overview/03-decisions.md) D-07 · 구현 규칙: [policy-chat-user-frontend 문서](../../../policy-chat-user-frontend/CLAUDE.md)

질문 API를 부르고 답변을 그리는 테스트 용도의 별도 프로젝트다. React + Vite 정적 파일이며 별도 사이트로 배포한다.

- 요청 상태로 대기/생성/검증/완료/재시도를 표시한다.
- 답변마다 출처를 함께 표시하고 원본으로 가는 link를 제공한다.
- SSE를 쓰면 `fetch` + `ReadableStream`으로 받는다. MVP는 검증이 끝난 최종 답변을 표시한다.
- 취소하면 AI upstream도 중단되도록 요청을 끊는다. 동시에 한 질문만 보낸다.
- 대화는 React state로만 유지한다. 답변 원문은 영구 DB에 저장하지 않는다.
- backend는 채팅 사이트의 origin만 CORS로 허용한다.
