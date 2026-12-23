---
paths:
  - "src/**/*.test.{ts,tsx}"
---

# 단위 테스트 (Vitest)

- 실행: `npm test`(`vitest run`). 파일은 대상 옆에 `<이름>.test.ts(x)`로 둔다.
- 필수 대상:
  1. `schemas/`의 검증 함수: BE와 같은 경계값
  2. `features/chunk/lib`의 트리 함수: 이동, 순서, 순환 거부, 분할·병합
  3. 로직이 있는 훅: `useRequest`, 폼 훅, 편집기 훅
  4. 입력이나 상태에 따라 표시가 바뀌는 Client Component(DRAFT가 아니면 읽기 전용 등)
- 대상 아님: async Server Component, rewrites, 스냅샷 테스트.
- 실제 API를 부르지 않는다. `vi.mock`으로 `features/*/api`를 대체한다.
- 화면 흐름은 Playwright로 확인한다([테스트 도구](../../../../docs/project/quality/02-test.md)).
