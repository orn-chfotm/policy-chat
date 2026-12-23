# Frontend (관리자)

게시판·게시글·청크를 관리하는 관리자 웹. Next.js(React, TypeScript), Node. 프로젝트 전체 문서는 [docs/README.md](../docs/README.md)를 따른다. 채팅 화면은 별도 프로젝트 [policy-chat-user-frontend](../policy-chat-user-frontend/CLAUDE.md)이다.

- 작업 전 [01-stack-and-structure.md](.claude/rules/01-stack-and-structure.md)와 아래 목록에서 해당 규칙을 확인한다.
- 구현 규칙은 주제별 md로 나눈다. 문서를 추가하면 이 목록도 갱신한다.

## 규칙 (`.claude/rules/`)
- [01-stack-and-structure.md](.claude/rules/01-stack-and-structure.md) — 기술 스택, 구조, 라이브러리 도입
- [structure/01-directory.md](.claude/rules/structure/01-directory.md) — app·features·shared 구조, 이름 규칙
- [component/01-server-client.md](.claude/rules/component/01-server-client.md) — Server / Client Component 구분
- [component/02-view-logic.md](.claude/rules/component/02-view-logic.md) — view와 로직 분리, 공통 UI
- [component/03-chunk-editor.md](.claude/rules/component/03-chunk-editor.md) — 청크 편집 화면, 드래그 앤 드롭, PDF 대조
- [data/01-fetch.md](.claude/rules/data/01-fetch.md) — 서버 조회, 브라우저 요청, Job 폴링
- [form/01-validation.md](.claude/rules/form/01-validation.md) — 폼과 입력 검증
- [error/01-handling.md](.claude/rules/error/01-handling.md) — 오류 처리
- [test/01-unit-test.md](.claude/rules/test/01-unit-test.md) — 단위 테스트
