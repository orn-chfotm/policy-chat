# Frontend(관리자) 기술 스택 / 구조

> 바탕: cashnest-frontend 문서. 화면 기능은 [관리자 웹](../../../docs/project/frontend/01-admin.md)을 따른다.

## 1. 기술 스택

| 구분 | 선택 | 비고 |
|---|---|---|
| 런타임 | Node.js LTS | 서버 렌더링 |
| 프레임워크 | Next.js (App Router) + React + TypeScript | |
| 첫 화면 조회 | Server Component + `fetch` | 캐시하지 않음 |
| 브라우저 요청 | Axios | 상대 경로 `/api` |
| 폴링 | TanStack Query | Job 상태 조회. 기술서 지정 |
| 계층 편집 | dnd-kit | 청크 드래그 앤 드롭. 기술서 지정 |
| 원본 대조 | PDF.js | 기술서 지정 |
| 스타일·UI | Tailwind CSS, shadcn/ui | |
| 폼·상태 | React `useState` + 검증 함수 + 커스텀 훅 | 폼·상태 관리 라이브러리 없음 |
| 테스트 | Vitest, React Testing Library, jsdom | |

표에 없는 라이브러리는 바로 설치하지 않는다. 필요한 문제, 라이브러리 없는 대안, 라이선스를 정리해 사용자 승인을 받은 뒤 도입한다.

### 시작 버전

cashnest의 조합을 시작점으로 쓰고 프로젝트 생성 때 빌드로 확인한다. `package.json`에는 범위(`^`) 없이 고정한다.

| 패키지 | 버전 |
|---|---|
| next / react / react-dom | 16.4.6 / 19.3.1 / 19.3.1 |
| typescript | 6.0.3 |
| tailwindcss / shadcn | 4.3.5 / 4.23.1 |
| axios | 1.21.1 |
| vitest / jsdom | 5.1.2 / 31.0.1 |

TanStack Query 5.108.9, dnd-kit core 6.3.1 / sortable 10.0.0, PDF.js 6.5.438은 cashnest에서 쓰지 않아 새로 정했다. 전체 버전은 `package.json`이 기준이다.

shadcn CLI로 컴포넌트를 추가하면 `cn` 패키지가 함께 설치된다. 지우고 `@/shared/lib/cn`을 import하게 고친다.

### 실행

- `npm run dev`는 `BE_INTERNAL_URL`이 필요하다. `.env.example`을 `.env.local`로 복사한다.
- 확인은 `npm run typecheck`, `npm test`, `npm run build`로 한다.

## 2. 구조

```text
policy-chat-admin-frontend/
├─ .claude/rules/
└─ src/
   ├─ app/        # 주소, 레이아웃, 조립
   ├─ features/   # board, post, chunk, job
   └─ shared/     # api, hooks, lib, ui(shadcn)
```

상세: [structure/01-directory.md](structure/01-directory.md)

## 3. 구현 규약
- 첫 화면 데이터는 Node 서버에서 조회해 Server Component로 그린다. 상호작용이 필요한 부분만 `'use client'`를 쓴다.
- 브라우저는 상대 경로 `/api`로 요청하고 Next.js `rewrites`가 backend로 보낸다. backend 주소는 환경변수 `BE_INTERNAL_URL`에 둔다.
- 브라우저는 backend API만 부른다. ES·PostgreSQL·Ollama를 직접 부르지 않는다.
- 로그인 화면과 사용자 식별은 현재 없다. 필요해지면 인증 문서를 추가한다.
- 주석·TSDoc은 한글로 쓴다([기준](../../../.claude/docs/ai-process/05-code-language.md)).
