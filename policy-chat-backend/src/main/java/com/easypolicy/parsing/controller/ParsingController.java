package com.easypolicy.parsing.controller;

import com.easypolicy.global.response.FailResponse;
import com.easypolicy.global.response.SuccessResponse;
import com.easypolicy.parsing.dto.ParseJobResponse;
import com.easypolicy.parsing.service.ParsingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "파일", description = "PDF 업로드와 텍스트 추출")
@RestController
@RequiredArgsConstructor
public class ParsingController {

    private final ParsingService parsingService;

    @Operation(summary = "PDF 업로드", description = "PDF를 저장하고 텍스트 추출과 초안 청크 작업을 만든다. 진행 상태는 작업 조회로 확인한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "작업 등록 성공"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: 파일이 없다. "
                    + "`PARSING_FILE_NOT_PDF`: PDF가 아니다. `FILE_SIZE_EXCEEDED`: 파일이 너무 크다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_NOT_DRAFT`: 작성 중인 게시글이 아니다. "
                    + "`POST_FILE_COUNT_EXCEEDED`: 파일 수 제한을 넘는다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping(path = "/api/posts/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SuccessResponse<List<ParseJobResponse>> upload(
            @Parameter(description = "게시글 id") @PathVariable Long id,
            @Parameter(description = "PDF 파일. 여러 개를 올릴 수 있다") @RequestPart("files") List<MultipartFile> files) {
        return SuccessResponse.of(parsingService.upload(id, files));
    }

    @Operation(summary = "텍스트 추출 작업 조회", description = "파일별 작업 상태와 실패 이유를 올린 순서로 조회한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @GetMapping("/api/posts/{id}/parse-jobs")
    public SuccessResponse<List<ParseJobResponse>> getJobs(
            @Parameter(description = "게시글 id") @PathVariable Long id) {
        return SuccessResponse.of(parsingService.getJobs(id));
    }

    @Operation(summary = "텍스트 추출 재시도", description = "실패한 작업을 다시 대기시킨다.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "재시도 등록 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다. "
                    + "`PARSING_JOB_NOT_FOUND`: 이 게시글의 작업이 아니다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_NOT_DRAFT`: 작성 중인 게시글이 아니다. "
                    + "`PARSING_JOB_NOT_FAILED`: 실패한 작업이 아니다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/posts/{postId}/parse-jobs/{jobId}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public SuccessResponse<ParseJobResponse> retry(@Parameter(description = "게시글 id") @PathVariable Long postId,
            @Parameter(description = "작업 id") @PathVariable Long jobId) {
        return SuccessResponse.of(parsingService.retry(postId, jobId));
    }

    @Operation(summary = "파일 삭제", description = "올린 파일과 추출 작업을 지운다. 이 파일을 출처로 쓰는 청크가 있으면 지울 수 없다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "삭제 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다. "
                    + "`POST_FILE_NOT_FOUND`: 이 게시글의 파일이 아니다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_NOT_DRAFT`: 작성 중인 게시글이 아니다. "
                    + "`POST_PARSING_IN_PROGRESS`: 텍스트 추출이 끝나지 않았다. "
                    + "`POST_FILE_IN_USE`: 이 파일을 출처로 쓰는 청크가 있다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @DeleteMapping("/api/posts/{postId}/files/{fileId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFile(@Parameter(description = "게시글 id") @PathVariable Long postId,
            @Parameter(description = "파일 id") @PathVariable Long fileId) {
        parsingService.removeFile(postId, fileId);
    }
}
