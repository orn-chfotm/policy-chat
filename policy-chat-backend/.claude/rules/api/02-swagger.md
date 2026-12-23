---
paths:
  - "src/main/java/**/{controller,dto,global}/**/*.java"
---

# Swagger(OpenAPI) 문서화

## 핵심 규칙
1. controller 클래스에 `@Tag`, 메서드마다 `@Operation(summary, description)`과 `@ApiResponses`를 단다. `method`는 쓰지 않는다.
2. 상태 코드와 오류 `code`는 [API 계약](../../../../docs/project/backend/01-api-contract.md)과 같게 쓴다. 다르면 고르지 않고 보고한다.
3. 실패 스키마는 `FailResponse`다. 예외 클래스를 스키마로 쓰지 않는다.
4. 성공 응답에는 `content`를 쓰지 않는다. 반환 타입에서 생성된다.
5. 모든 API에 공통인 500은 `global/config/OpenApiConfig`가 붙인다. 메서드에 반복하지 않는다.
6. 같은 상태의 오류가 여럿이면 한 `@ApiResponse` 설명에 함께 쓴다. 같은 상태 코드를 두 번 쓰면 뒤의 것만 남는다.
7. DTO 필드는 `@Schema(description, example)`로 설명한다. 검증 어노테이션이 나타내는 제약은 반복하지 않는다. 요청 본문 DTO의 `@AssertTrue` 메서드에는 `@Schema(hidden = true)`를 붙인다.
8. 조회 조건 record에는 `@ParameterObject`를 붙인다.
9. 설명은 한글로 쓴다. `prod` 프로파일에서는 API 문서와 Swagger UI를 끈다.

```java
@Tag(name = "게시글", description = "게시글 작성·복제·승인")
@RestController
@RequiredArgsConstructor
public class PostController {

    @Operation(summary = "게시글 승인", description = "검수를 마친 게시글의 내용을 동결한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "승인 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_NOT_DRAFT`: 작성 중인 게시글이 아니다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/posts/{id}/approve")
    public SuccessResponse<PostResponse> approve(@Parameter(description = "게시글 id") @PathVariable Long id) {
        return SuccessResponse.of(postService.approve(id));
    }
}
```

생성 결과는 `/v3/api-docs` 테스트로 확인한다: 오류 스키마가 `FailResponse`인지, 공통 500이 붙는지, 숨긴 필드가 나오지 않는지.
