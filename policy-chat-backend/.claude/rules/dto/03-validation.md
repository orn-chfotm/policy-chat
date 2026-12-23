---
paths:
  - "src/main/java/**/{controller,service,dto,domain}/**/*.java"
---

# DTO 입력 검증

## 핵심 규칙
1. 입력 DTO의 record 필드에 `jakarta.validation` 제약을 선언한다. 응답 DTO에는 붙이지 않는다.
2. Controller 파라미터에 `@Valid`를 붙인다. 없으면 제약이 실행되지 않는다.
3. 요청의 숫자는 래퍼 타입으로 선언한다. 필수 값은 `@NotNull`·`@NotBlank`·`@NotEmpty`를 함께 붙인다.
4. 중첩 객체와 컬렉션 원소에도 `@Valid`를 붙인다.
5. 모든 제약에 한국어 `message`를 적는다. 컬럼명·정규식 같은 내부 정보를 넣지 않고 제한 값은 `{max}`로 참조한다.
6. 필드 간 조건은 `is`로 시작하는 `@AssertTrue` 메서드로 검사한다. 필드가 `null`이면 `true`를 반환한다.
7. 값만으로 판단하는 것은 DTO에서, DB 조회가 필요한 것은 Service에서 검사한다.
8. 쿼리 파라미터는 하나여도 record(`@ModelAttribute`)로 받는다. `@RequestParam`의 형식 오류는 `details`가 빠진다.

## DTO와 Service의 구분

| 검증 | 위치 | 실패 응답 |
|---|---|---|
| 필수, 길이, 범위, 형식, 필드 간 조건 | DTO 제약 | 400 `INVALID_INPUT` + `details` |
| 부모가 같은 글인지, 트리 순환, DRAFT 여부, 동시 편집 | Service·Entity | 도메인 예외 코드 |

```java
public record PostCreateRequest(
        @NotBlank(message = "제목을 입력해주세요.")
        String title
) {
    public PostCreateRequest {
        title = title == null ? null : title.strip(); // 공백 제거 후 검사
    }
}
```

compact constructor에서는 값만 정리하고 검사하지 않는다. 글자 수 제한 값은 정해진 뒤 `@Size`로 추가한다.

## 테스트

제약을 추가하면 허용되는 경계값과 거부되는 경계값을 테스트한다. `@Valid` 누락은 API 테스트에서 잘못된 요청이 400인지로 확인한다.
