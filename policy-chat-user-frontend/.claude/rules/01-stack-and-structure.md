# Chat 기술 스택 / 구조

## 1. 목적과 범위
- backend의 질문 API를 부르고 결과를 화면에 그린다. 공통 모듈(`src/ai-chat`)은 다른 사이트에도 넣어 쓰고, 화면(`App`)은 **테스트 용도**다. 관리자 기능은 넣지 않는다.
- 별도 사이트로 배포한다. 관리자 프로젝트(`policy-chat-admin-frontend/`)와 코드를 공유하지 않는다.
- 로그인과 사용자 식별은 현재 없다.

## 2. 스택

| 구분 | 선택 |
|---|---|
| 빌드 | Vite, React, TypeScript |
| 요청 | 브라우저 `fetch`. SSE 응답을 `ReadableStream`으로 읽는다 |
| 상태 | 공통 모듈의 메모리. React 상태나 상태 관리 라이브러리로 관리하지 않는다 |
| 배포 | 정적 파일. Docker 컨테이너로 만들지 않는다 |
| 테스트 | 도구를 정하지 않았다. 빌드한 뒤 Vite 화면과 프레임워크 없는 HTML 페이지에서 확인한다 |

이 밖의 라이브러리는 필요할 때 [도입 절차](../../../policy-chat-admin-frontend/.claude/rules/01-stack-and-structure.md)를 거친다.

## 3. 구조

```text
policy-chat-user-frontend/
├─ .claude/rules/
├─ index.html        # 테스트용 화면
├─ example.html      # 프레임워크 없는 확인 페이지. 빌드한 ai-chat.js를 쓴다
└─ src/
   ├─ ai-chat/       # 공통 모듈. React를 import하지 않는다
   │                 # client(요청, SSE), template(HTML), controller(이벤트, 상태, mount), 기본 CSS
   ├─ react/         # AiChat: React·Next용 연결 컴포넌트
   └─ App            # 시안 A를 입힌 테스트용 화면
```

고정된 HTML 구조, class, 상태 값, 이벤트는 [공통 모듈 계약](02-module-contract.md)을 따른다.

파일 이름은 관리자의 [이름 규칙](../../../policy-chat-admin-frontend/.claude/rules/structure/01-directory.md)을 따른다.

## 4. 규칙
1. 질문은 `POST /api/chat/query`로 보낸다. 그 밖에는 채팅용 원본 파일 링크(`GET /api/chat/posts/{postId}/files/{fileId}`)만 쓴다. 관리자용 파일 경로는 쓰지 않는다. 링크는 새 탭으로 열고 `rel="noopener noreferrer"`를 넣는다. 형식은 [API 계약](../../../docs/project/backend/01-api-contract.md)을 따른다.
2. 사이트 주소가 backend와 다르므로 backend가 이 사이트의 origin을 CORS로 허용해야 한다. backend 주소는 Vite 환경변수로 둔다. 이 값은 브라우저에 공개되므로 비밀값을 넣지 않는다.
3. 답변마다 출처(제목, 조항 번호, 쪽, 시행일)와 근거 원문을 함께 그린다. 출처가 없는 답변을 일반 답변처럼 보이지 않는다.
4. `NO_EVIDENCE`, `CONFLICT`, `NEEDS_CLARIFICATION`, `NEEDS_CONFIRMATION`은 오류가 아니라 안내로 그린다. 오류는 HTTP 응답과 SSE `error` 이벤트를 `code`로 똑같이 처리한다.
5. 상태는 대기·생성·검증·완료·재시도로 구분한다. 동시에 한 질문만 보낸다.
6. 취소하면 `AbortController`로 요청을 끊는다.
7. 대화는 공통 모듈의 메모리에만 유지한다. localStorage 등에 저장하지 않는다.
8. 답변을 HTML로 삽입하지 않고 텍스트로 그린다.
