package com.easypolicy.indexing.controller;

import com.easypolicy.global.response.FailResponse;
import com.easypolicy.global.response.SuccessResponse;
import com.easypolicy.indexing.dto.IndexingJobResponse;
import com.easypolicy.indexing.service.IndexingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "발행", description = "발행 요청과 색인 작업의 조회·재시도")
@RestController
@RequiredArgsConstructor
public class IndexingController {

    private final IndexingService indexingService;

    @Operation(summary = "발행 요청", description = "게시글의 전체 색인 작업을 만든다. 같은 글에 같은 키로 다시 요청하면 "
            + "기존 작업을 돌려준다. 진행 상태는 작업 조회로 확인한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "작업 등록 성공"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: `Idempotency-Key`가 없거나 "
                    + "길이가 올바르지 않다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_NOT_PUBLISHABLE`: 승인했거나 보관한 글이 아니다. "
                    + "`INDEXING_JOB_IN_PROGRESS`: 같은 게시판에 진행 중인 작업이 있다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/posts/{id}/publish")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SuccessResponse<IndexingJobResponse> publish(@Parameter(description = "게시글 id") @PathVariable Long id,
            @Parameter(description = "중복 요청을 구별하는 키. 1~100자")
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 100) String idempotencyKey) {
        return SuccessResponse.of(indexingService.publish(id, idempotencyKey));
    }

    @Operation(summary = "색인 작업 조회", description = "작업의 상태, 진행률, 실패 이유를 조회한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "`INDEXING_JOB_NOT_FOUND`: 작업이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @GetMapping("/api/jobs/{id}")
    public SuccessResponse<IndexingJobResponse> get(@Parameter(description = "작업 id") @PathVariable Long id) {
        return SuccessResponse.of(indexingService.get(id));
    }

    @Operation(summary = "게시글의 색인 작업 목록", description = "게시글의 색인 작업을 최근 것부터 조회한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @GetMapping("/api/posts/{id}/indexing-jobs")
    public SuccessResponse<List<IndexingJobResponse>> getAll(
            @Parameter(description = "게시글 id") @PathVariable Long id) {
        return SuccessResponse.of(indexingService.getAll(id));
    }

    @Operation(summary = "색인 재시도", description = "실패한 작업을 처음부터 다시 대기시킨다.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "재시도 등록 성공"),
            @ApiResponse(responseCode = "404", description = "`INDEXING_JOB_NOT_FOUND`: 작업이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`INDEXING_JOB_NOT_FAILED`: 실패한 작업이 아니다. "
                    + "`POST_NOT_PUBLISHABLE`: 승인했거나 보관한 글이 아니다. "
                    + "`INDEXING_JOB_IN_PROGRESS`: 같은 게시판에 진행 중인 작업이 있다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/jobs/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SuccessResponse<IndexingJobResponse> retry(@Parameter(description = "작업 id") @PathVariable Long id) {
        return SuccessResponse.of(indexingService.retry(id));
    }
}
