---
paths:
  - "src/main/java/**/*.java"
---

# Javadoc

## 핵심 규칙
1. 이름과 시그니처만으로 알 수 없는 것을 쓴다: 업무 규칙, 부수 효과, null·빈 값의 의미, 정렬, 던지는 오류 코드.
2. `@throws`에 예외 클래스와 오류 코드, 조건을 함께 쓴다. `@param`·`@return`은 이름으로 알 수 없을 때만 쓴다.
3. 이름을 다시 말하는 Javadoc, `@author`·`@since`는 쓰지 않는다.

| 대상 | 기준 |
|---|---|
| controller | 쓰지 않는다. swagger가 맡는다 |
| service public 메서드 | 반드시 쓴다 |
| `*QueryRepository` 메서드 | 쓴다. 조건·정렬·부수 효과 |
| 파생 쿼리, 오류 코드 enum, private 메서드 | 쓰지 않는다 |
| DTO record | 어느 API의 무엇인지 한 줄 |
| Entity | 상태 변경 메서드에 규칙이 있을 때 |
| port interface | 쓴다. 입력·출력의 의미, 실패할 때의 동작 |

```java
/**
 * 글 전체를 같은 게시판의 새 DRAFT로 복제한다. 청크 id를 새로 발급하고 부모·관계·출처를 새 id로 다시 연결한다.
 *
 * @throws ApplicationException {@code POST_NOT_FOUND}: 원본 게시글이 없을 때
 */
@Transactional
public PostResponse copy(Long postId) {
    // ...
}
```
