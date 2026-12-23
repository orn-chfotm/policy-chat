# 소스 코드의 언어 (주석·문서화 문자열)

> 적용: `policy-chat-backend/`, `policy-chat-admin-frontend/`, `policy-chat-user-frontend/`의 소스·테스트 코드

## 핵심 규칙
1. 주석과 문서화 문자열은 한글로 쓴다.
2. 영어는 식별자·기술 용어·코드 값에만 섞는다.
3. 코드 이름과 기계가 읽는 문자열은 기존 규칙 그대로 둔다.

---

## 규칙 1. 주석과 문서화 문자열은 한글로 쓴다

대상:
- 한 줄·블록 주석(`//`, `/* */`, JSX의 `{/* */}`)
- Javadoc, TSDoc/JSDoc의 본문과 태그 설명(`@param`, `@return`, `@throws` 뒤의 설명). 태그 이름과 `{@link}`·`{@code}`는 그대로 쓴다
- 테스트 코드 안의 설명 주석
- `TODO`·`FIXME` 주석의 본문(접두어는 그대로)
- Swagger(springdoc) 어노테이션의 사람이 읽는 문자열: `@Tag`의 `name`·`description`, `@Operation`의 `summary`·`description`, `@ApiResponse`의 `description`, `@Parameter`의 `description`, `@Schema`의 `description`. `example` 같은 값은 실제 값 그대로 쓴다

어노테이션을 어디에 어떻게 붙이는지는 BE 문서가 정하고, 언어는 이 문서를 따른다.

✅ 올바른 예
```java
/**
 * 승인된 게시글의 색인 Job을 만든다.
 *
 * @param postId 발행할 게시글 id
 * @return 생성한 Job 정보
 */
```
```java
@Tag(name = "게시글", description = "작성, 복제, 승인, 발행")
@Operation(summary = "발행 요청", description = "승인된 게시글의 색인 Job을 만든다.")
@ApiResponse(responseCode = "404", description = "게시글이 없음")
```
```tsx
// 임시 헤더. 공통 내비게이션은 이후 topic에서 만든다.
```

❌ 금지 예
```java
// ❌ 설명 문자열이 영어 문장
@Operation(summary = "publish post", description = "Create an indexing job for the approved post")
```
```tsx
// ❌ 새로 쓴 주석이 영어 문장
// Temporary header. The common navigation is made in a later topic.
```

## 규칙 2. 영어는 식별자·기술 용어·코드 값에만 섞는다

| 영어로 쓰는 것 | 예 |
|---|---|
| 클래스·메서드·변수 이름 | `PostController`, `publish()`, `useChunkEditor` |
| 약어·기술 용어 | embedding, kNN, BM25, RRF, lease, Spring AI |
| API 경로·필드·enum 값·예외 코드 | `/api/chat/query`, `postId`, `DRAFT`, `NO_EVIDENCE` |
| HTTP 메서드·상태 | POST, 401 |

한글로 굳은 일반어(게시판, 게시글, 청크, 색인, 화면)는 한글로 쓴다. 문장 안의 식별자는 Javadoc `{@code}`·`{@link}`, TSDoc 백틱이나 `{@link}`로 감싼다.

✅ 올바른 예
```java
/**
 * 게시글을 복제한다. 새 글은 {@code DRAFT}로 만들고 원본은 바꾸지 않는다.
 */
```
```ts
/** `parentId`가 자기 하위 청크이면 이동을 거부한다. */
```

❌ 금지 예
```java
// ❌ 기술 용어를 억지로 우리말로 바꿔 뜻이 흐려짐
@Operation(summary = "질문", description = "박아넣기 값으로 가까운 이웃을 찾아 답한다.")
```

## 규칙 3. 코드 이름과 기계가 읽는 문자열은 그대로 둔다

이 문서의 대상이 아니다. 각 기존 규칙을 따른다.
- 식별자, 파일·폴더 이름: [FE 이름 규칙](../../policy-chat-admin-frontend/.claude/rules/structure/01-directory.md), [BE 구조](../../policy-chat-backend/.claude/rules/01-stack-and-structure.md)
- 테스트 이름: BE 테스트 메서드 이름(영어 camelCase)과 FE `describe`·`it` 문자열은 지금 방식 그대로 쓴다
- 로그 메시지, 개발자용 예외 메시지(예: `fetchPosts failed: ${status}`), 사용자에게 보이는 `message`(이미 한국어 규칙: [BE 검증](../../policy-chat-backend/.claude/rules/dto/03-validation.md), [BE 예외](../../policy-chat-backend/.claude/rules/exception/01-exception.md))
- 도구 지시 주석: `eslint-disable-next-line ...`, `@ts-expect-error`, `@SuppressWarnings`
- 커밋 메시지 prefix, 브랜치 이름
- 도구가 생성한 파일(shadcn/ui 생성 파일 등)과 외부에서 가져온 코드의 주석

❌ 금지 예
```ts
// ❌ 식별자를 한글로 지음
const 게시글목록 = await getPosts();
// ❌ 도구 지시 주석을 번역해 동작하지 않음
// 린트 끄기: react-hooks/exhaustive-deps
```
