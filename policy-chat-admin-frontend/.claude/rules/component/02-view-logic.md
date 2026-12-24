---
paths:
  - "src/**/*.{ts,tsx}"
---

# view와 로직 분리, 공통 UI

## 1. 분리 기준

| 상황 | 처리 |
|---|---|
| 폼 | 검증은 `schema`, 제출 처리는 훅 |
| 브라우저의 API 호출 | 항상 훅 |
| 열기·닫기 같은 간단한 상태 | view에 둔다 |
| 그 밖의 이벤트 처리 | 약 10줄을 넘거나 조건 분기가 여러 개면 분리 |

- 상태를 쓰는 로직은 훅, 상태가 없는 계산은 일반 함수(`lib/`)로 둔다.
- view는 필요한 값과 함수를 훅에서 가져온다. view에서 Axios를 직접 부르지 않는다.

```tsx
'use client';

export function ApproveButtonView({ postId }: { postId: number }) {
  const { onApprove, isPending } = useApprovePost(postId);
  return <Button disabled={isPending} onClick={onApprove}>승인</Button>;
}
```

## 2. 공통 UI
1. shadcn/ui 컴포넌트는 `shared/ui/`에 두고 도메인 로직을 넣지 않는다. 도메인에 맞춘 조합은 `features/`에서 만든다.
2. 스타일은 Tailwind 클래스로 쓰고 조건부 클래스는 `cn`으로 합친다. 클래스 이름을 문자열로 조립하지 않는다.
3. 인라인 style은 실행 중에 정해지는 값(드래그 위치 등)에만 쓴다.
4. 디자인이 있는 작업은 `docs/artifacts/design/<topic>/`의 채택안을 따른다. 편집 화면은 [결정 D-20](../../../../docs/project/overview/03-decisions.md)의 이미지를 따른다.
5. 규정 본문을 `dangerouslySetInnerHTML`로 넣지 않는다.
