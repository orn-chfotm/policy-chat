# Chat 기술 스택 / 구조

## 1. 목적과 범위
- backend의 질문 API를 부르고 결과를 화면에 그린다. **테스트 용도**이며 관리자 기능은 넣지 않는다.
- 별도 사이트로 배포한다. 관리자 프로젝트(`policy-chat-admin-frontend/`)와 코드를 공유하지 않는다.
- 로그인과 사용자 식별은 현재 없다.

## 2. 스택

| 구분 | 선택 |
|---|---|
| 빌드 | Vite, React, TypeScript |
| 요청 | 브라우저 `fetch`. SSE 응답을 `ReadableStream`으로 읽는다 |
| 상태 | React `useState`. 상태 관리 라이브러리 없음 |
| 배포 | 정적 빌드를 nginx로 제공 |
| 테스트 | 도구를 정하지 않았다. 빌드로 확인한다 |

이 밖의 라이브러리는 필요할 때 [도입 절차](../../../policy-chat-admin-frontend/.claude/rules/01-stack-and-structure.md)를 거친다.

## 3. 구조

```text
policy-chat-user-frontend/
├─ .claude/rules/
└─ src/
   ├─ api/          # 질문 요청
   ├─ components/   # 입력, 답변, 출처
   ├─ hooks/        # 요청 상태, 취소
   └─ types/
```

파일 이름은 관리자의 [이름 규칙](../../../policy-chat-admin-frontend/.claude/rules/structure/01-directory.md)을 따른다.

## 4. 규칙
1. 질문은 `POST /api/chat/query`로 보낸다. 그 밖에는 채팅용 원본 파일 링크(`GET /api/chat/posts/{postId}/files/{fileId}`)만 쓴다. 관리자용 파일 경로는 쓰지 않는다. 링크는 새 탭으로 열고 `rel="noopener noreferrer"`를 넣는다. 형식은 [API 계약](../../../docs/project/backend/01-api-contract.md)을 따른다.
2. 사이트 주소가 backend와 다르므로 backend가 이 사이트의 origin을 CORS로 허용해야 한다. backend 주소는 Vite 환경변수로 둔다. 이 값은 브라우저에 공개되므로 비밀값을 넣지 않는다.
3. 답변마다 출처(제목, 조항 번호, 쪽, 시행일)와 근거 원문을 함께 그린다. 출처가 없는 답변을 일반 답변처럼 보이지 않는다.
4. `NO_EVIDENCE`, `CONFLICT`, `NEEDS_CLARIFICATION`은 오류가 아니라 안내로 그린다. 오류는 HTTP 응답과 SSE `error` 이벤트를 `code`로 똑같이 처리한다.
5. 상태는 대기·생성·검증·완료·재시도로 구분한다. 동시에 한 질문만 보낸다.
6. 취소하면 `AbortController`로 요청을 끊는다.
7. 대화는 React 상태로만 유지한다. localStorage 등에 저장하지 않는다.
8. 답변을 HTML로 삽입하지 않고 텍스트로 그린다.
