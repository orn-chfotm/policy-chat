---
paths:
  - "src/features/**"
---

# 폼과 입력 검증

> 제한 값과 문구는 [BE 입력 검증](../../../../policy-chat-backend/.claude/rules/dto/03-validation.md)과 맞춘다.

## 핵심 규칙
1. 폼은 검증(`schemas/`), 훅(상태·제출), view(화면)로 나눈다.
2. 입력 상태는 문자열로 보관하고 제출할 때 BE 요청 타입으로 바꾼다. BE에 보내지 않는 값은 이때 뺀다.
3. FE 검증이 있어도 BE 검증은 필요하다. BE 제한을 바꾸면 같은 작업에서 FE도 바꾼다.
4. 입력 오류는 입력창 아래에 표시한다. 입력창의 `name`은 BE 요청 필드 이름과 같게 한다.
5. BE의 `details`도 `field`가 같은 입력창 아래에 표시하고, 대응하는 입력창이 없으면 공통 알림으로 보인다.
6. DB 조회가 필요한 검증은 FE에 만들지 않고 BE 응답을 표시한다.

```ts
export function validatePostForm(values: PostFormInput) {
  const errors: FormErrors<PostFormInput> = {};
  if (values.title.trim() === '') { // BE: @NotBlank
    errors.title = '제목을 입력해주세요.';
  }
  return errors; // 오류가 없는 필드는 넣지 않는다
}
```

파일 업로드는 PDF인지와 파일 수·크기를 FE에서 먼저 알려 주되 최종 검사는 BE가 한다. 제한 값은 [미결 Q-14](../../../../docs/project/overview/02-open-questions.md)다.
