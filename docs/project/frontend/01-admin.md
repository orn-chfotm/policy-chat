# 관리자 웹

> 근거: 기술서 v6.0 §04, §09, §15, §23, §29 · 변경: [overview/03-decisions](../overview/03-decisions.md) D-03, D-06, D-09 · 구현 규칙: [policy-chat-admin-frontend 문서](../../../policy-chat-admin-frontend/CLAUDE.md)

화면 목록과 레이아웃은 기술서에 없다. 여기에는 기능과 연동 방식만 적는다.

## 1. 기능

| 기능 | 내용 |
|---|---|
| 게시판·게시글 | 등록, 전체 복제, 작성/승인/발행/과거 상태 표시 |
| 입력 | PDF 업로드, 직접 기입. 파싱 상태 표시 |
| 청크 편집 | 자동 청킹 결과를 수정, 분할·병합. DRAFT만 가능 |
| 연결 | 드래그 앤 드롭으로 부모-자식 연결. 함께 읽을 청크는 버튼으로 대상과 종류(공통/예외/참조)를 골라 연결 |
| 원본 대조 | PDF.js로 원문·페이지·표 확인 |
| 승인 | 내용 동결 |
| 발행 | 승인된 글이나 과거 글을 골라 ES에 반영. 진행률(total/processed), 단계·오류·재시도 표시 |

## 2. 연동

- 발행 상태는 `GET /api/jobs/{id}`를 2.5초 간격에서 시작해 폴링한다.
- 동시 편집 충돌은 서버가 감지한다([database/postgresql/01-data-model](../database/postgresql/01-data-model.md) 3절).
- 로그인과 사용자 식별은 현재 없다. 추후 사용자 식별이나 관리자 로그인 페이지가 필요할 수 있다.
- 브라우저는 backend의 `/api/**`만 호출한다. API 형식은 [backend/01-api-contract](../backend/01-api-contract.md)를 따른다.
