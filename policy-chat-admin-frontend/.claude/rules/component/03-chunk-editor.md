---
paths:
  - "src/features/chunk/**"
---

# 청크 편집 화면

> 업무 규칙: [게시글과 청킹](../../../../docs/project/backend/02-post-and-chunking.md)

파일에서 자동으로 만든 청크를 관리자가 확인·수정하고 승인하는 화면이다. 자동 결과는 초안이며 최종 내용은 관리자가 확정한다.

## 1. 기능

| 기능 | 내용 |
|---|---|
| 원본 대조 | PDF.js로 원문을 보며 청크의 페이지·표를 확인 |
| 내용 수정 | 카드에서 제목·본문을 바로 고치고, 연필 버튼으로 유형·조항 번호·시행일·분할·병합을 연다 |
| 부모-자식 연결 | 청크를 드래그 앤 드롭해 부모와 순서를 바꾼다(`parent_id`, `sort_order`) |
| 관계 연결 | 함께 읽어야 할 청크를 잇는다(`chunk_relations`). 드래그하지 않고 "연관 청크 추가" 버튼으로 대상과 종류(공통/예외/참조)를 고른다 |
| 저장·승인·발행 | 저장은 DRAFT에 반영. 승인하면 편집할 수 없다. 발행(ES 반영)은 승인과 별도의 버튼이다 |

## 2. 구현 규칙
1. 드래그 앤 드롭은 dnd-kit을 쓴다. 트리 계산(이동, 순서, 순환 검사)은 상태 없는 함수로 `features/chunk/lib`에 두고 단위 테스트한다.
2. 자기 자신이나 자기 하위로는 옮길 수 없다. FE에서 막아도 BE가 다시 검사한다.
3. 편집 상태는 편집기 훅 하나(`useChunkEditor`)가 가진다. 한 번에 청크 하나만 고치고, 고친 내용은 저장할 때까지 트리에 넣지 않는다. 저장할 때 트리 전체를 `PUT /api/posts/{id}/chunks`로 보낸다. 청크는 `key`로 가리키고(기존 청크는 id 문자열, 새 청크는 임시 값) 조회에서 받은 `updatedAt`을 함께 보낸다.
4. 다른 곳에서 먼저 저장해 409를 받으면 내용을 덮어쓰지 않고 알린다. 입력 중인 내용을 지우지 않는다.
5. 저장하지 않은 변경이 있으면 승인·발행 버튼을 쓸 수 없게 한다.
6. DRAFT가 아니면 읽기 전용으로 그린다.
7. 고친 채 포커스가 나가면 저장할지 묻는다. 나가지 않은 것으로 볼 영역에는 `EDIT_SCOPE` 속성과 `leaveOnBlur`를 붙인다. 포커스가 있는 버튼을 없앨 때는 먼저 `keepFocusInCard`를 부른다. 포커스를 잃으면 나갈 때 물을 수 없다.

```ts
// features/chunk/lib/canMove.ts
export function canMove(chunks: ChunkNode[], id: number, newParentId: number | null): boolean {
  const parentOf = new Map(chunks.map((chunk) => [chunk.id, chunk.parentId]));
  for (let current = newParentId; current !== null; current = parentOf.get(current) ?? null) {
    if (current === id) {
      return false;
    }
  }
  return true;
}
```
