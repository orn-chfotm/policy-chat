---
paths:
  - "src/main/java/**/{controller,dto,global}/**/*.java"
---

# API 응답 형식

## 핵심 규칙
1. 성공은 `SuccessResponse`, 실패는 `FailResponse`로 감싼다.
2. `success` 필드를 두지 않는다. 성공 여부는 HTTP 상태 코드로 판단한다.
3. 실패를 2xx에 담지 않는다. 본문이 없는 성공은 204다.
4. 페이지는 `PageResponse`를 `data`에 담는다. Spring `Page`를 노출하지 않는다.
5. SSE와 파일 다운로드는 감싸지 않는다.

```java
public record SuccessResponse<T>(T data) {
    public static <T> SuccessResponse<T> of(T data) {
        return new SuccessResponse<>(data);
    }
}

public record FailResponse(String code, String message, List<Detail> details) {
    public record Detail(String field, String reason) {
    }
}

public record PageResponse<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
}
```

```json
{ "data": { "jobId": 10 } }
```
```json
{ "code": "POST_NOT_FOUND", "message": "게시글을 찾을 수 없습니다.", "details": [] }
```

## 비동기 요청

파싱과 발행은 202로 job id를 반환한다. 진행 상태는 조회 API로 확인한다.

```java
@PostMapping("/api/posts/{id}/publish")
@ResponseStatus(HttpStatus.ACCEPTED)
public SuccessResponse<IndexingJobResponse> publish(
        @PathVariable Long id, @RequestHeader("Idempotency-Key") String idempotencyKey) {
    return SuccessResponse.of(publishService.request(id, idempotencyKey));
}
```

`details[].field`는 요청 DTO의 필드 이름과 같아야 한다. FE가 이 이름으로 입력창을 찾는다.
