---
paths:
  - "src/**"
---

# 디렉터리 구조와 이름

## 핵심 규칙
1. `app/`은 주소와 조립만, 도메인 코드는 `features/<domain>/`, 공통 코드는 `shared/`에 둔다.
2. 의존 방향은 `app → features → shared`다. `shared`는 도메인을 모른다.
3. 도메인끼리는 직접 import하지 않고 `app/`에서 조립한다.
4. `page.tsx`는 URL 값(`params`, `searchParams`는 `Promise`)을 읽어 view에 넘기는 조립만 한다.
5. URL을 바꾸지 않고 화면을 묶을 때 route group `(이름)`을 쓴다.

```text
src/
├─ app/                      # 화면 경로는 화면 설계 때 정한다
├─ features/
│  ├─ board/                 # 게시판
│  ├─ post/                  # 게시글 작성·복제·승인·발행
│  ├─ chunk/                 # 청크 트리 편집, 관계 연결, PDF 대조
│  └─ job/                   # 파싱·색인 진행 상태
│     (필요한 것만: api, components, hooks, schemas, lib, types)
└─ shared/
   ├─ api/  hooks/  lib/
   └─ ui/                    # shadcn/ui
```

## 이름

| 역할 | 형식 | 예 |
|---|---|---|
| 폴더 | kebab-case | `post-copy/` |
| view | `PascalCase.view.tsx`, 컴포넌트 `XxxView` | `ChunkTree.view.tsx` |
| 훅 | `useXxx.ts` | `useChunkTree.ts` |
| 입력 검증 | `xxx.schema.ts` | `postForm.schema.ts` |
| 브라우저 API | `xxx.api.ts` | `post.api.ts` |
| 서버 API | `xxx.server.api.ts` | `post.server.api.ts` |
| 타입 | `xxx.types.ts` | `chunk.types.ts` |
| 상태 없는 함수 | `camelCase.ts` (`lib/`) | `moveChunk.ts` |

- Next.js 예약 파일(`page.tsx`, `layout.tsx`, `loading.tsx`, `error.tsx`, `not-found.tsx`)과 shadcn/ui 생성 파일은 접미사를 붙이지 않는다.
- BE와 주고받는 필드는 BE의 이름을 그대로 쓴다.
