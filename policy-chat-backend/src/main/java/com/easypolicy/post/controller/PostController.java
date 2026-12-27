package com.easypolicy.post.controller;

import com.easypolicy.global.response.FailResponse;
import com.easypolicy.global.response.SuccessResponse;
import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.dto.PostApproveRequest;
import com.easypolicy.post.dto.PostCopyResponse;
import com.easypolicy.post.dto.PostCreateRequest;
import com.easypolicy.post.dto.PostDetailResponse;
import com.easypolicy.post.dto.PostListResponse;
import com.easypolicy.post.dto.PostResponse;
import com.easypolicy.post.dto.PostTitleRequest;
import com.easypolicy.post.service.PostDeletionService;
import com.easypolicy.post.service.PostFileService;
import com.easypolicy.post.service.PostFileStorage;
import com.easypolicy.post.service.PostService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "게시글", description = "게시글 작성·복제·승인")
@RestController
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;
    private final PostDeletionService postDeletionService;
    private final PostFileService postFileService;
    private final PostFileStorage postFileStorage;

    @Operation(summary = "게시글 등록", description = "파일과 청크가 없는 작성 중 게시글을 만든다.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "등록 성공"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: 입력값이 올바르지 않다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "404", description = "`BOARD_NOT_FOUND`: 게시판이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/boards/{id}/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public SuccessResponse<PostResponse> create(@Parameter(description = "게시판 id") @PathVariable Long id,
            @Valid @RequestBody PostCreateRequest request) {
        return SuccessResponse.of(postService.create(id, request));
    }

    @Operation(summary = "게시글 목록", description = "게시판의 모든 게시글을 최근에 만든 순서로 조회한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "`BOARD_NOT_FOUND`: 게시판이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @GetMapping("/api/boards/{id}/posts")
    public SuccessResponse<PostListResponse> getAll(@Parameter(description = "게시판 id") @PathVariable Long id) {
        return SuccessResponse.of(postService.getAll(id));
    }

    @Operation(summary = "게시글 조회", description = "게시글과 올린 파일을 조회한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @GetMapping("/api/posts/{id}")
    public SuccessResponse<PostDetailResponse> get(@Parameter(description = "게시글 id") @PathVariable Long id) {
        return SuccessResponse.of(postService.get(id));
    }

    @Operation(summary = "게시글 제목 수정", description = "작성 중인 게시글의 제목을 바꾼다. 응답의 새 수정 시각을 다음 저장에 쓴다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "수정 성공"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: 입력값이 올바르지 않다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "404", description = "`POST_UPDATE_FAILED`: 수정할 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_NOT_DRAFT`: 작성 중인 게시글이 아니다. "
                    + "`POST_EDIT_CONFLICT`: 조회한 뒤에 글이 바뀌었다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PatchMapping("/api/posts/{id}")
    public SuccessResponse<PostResponse> rename(@Parameter(description = "게시글 id") @PathVariable Long id,
            @Valid @RequestBody PostTitleRequest request) {
        return SuccessResponse.of(postService.rename(id, request));
    }

    @Operation(summary = "게시글 복제", description = "글 전체를 같은 게시판의 새 작성 중 게시글로 복제한다. 원본은 바뀌지 않는다.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "복제 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_PARSING_IN_PROGRESS`: 원본의 텍스트 추출이 끝나지 않았다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/posts/{id}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    public SuccessResponse<PostCopyResponse> copy(
            @Parameter(description = "원본 게시글 id") @PathVariable Long id) {
        return SuccessResponse.of(postService.copy(id));
    }

    @Operation(summary = "게시글 승인", description = "검수를 마친 게시글의 내용을 동결한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "승인 성공"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: 입력값이 올바르지 않다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_NOT_DRAFT`: 작성 중인 게시글이 아니다. "
                    + "`POST_EDIT_CONFLICT`: 조회한 뒤에 글이 바뀌었다. "
                    + "`POST_PARSING_IN_PROGRESS`: 텍스트 추출이 끝나지 않았다. "
                    + "`POST_CONTENT_INCOMPLETE`: 본문이 있는 청크가 없거나 본문이 빈 청크가 있다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/posts/{id}/approve")
    public SuccessResponse<PostResponse> approve(@Parameter(description = "게시글 id") @PathVariable Long id,
            @Valid @RequestBody PostApproveRequest request) {
        return SuccessResponse.of(postService.approve(id, request));
    }

    @Operation(summary = "게시글 삭제", description = "게시글과 청크·파일 기록·작업을 모두 지운다. "
            + "다른 글이 쓰지 않는 원본 파일은 커밋 뒤에 지우며, 지우지 못해도 삭제는 성공한다.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "삭제 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_DELETE_FAILED`: 삭제할 게시글이 없다. 이미 삭제되었을 수 있다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_PUBLISHED_NOT_DELETABLE`: 발행 중인 글이다. "
                    + "`POST_INDEXING_IN_PROGRESS`: 이 글의 색인 작업이 진행 중이다. "
                    + "`POST_PARSING_IN_PROGRESS`: 텍스트 추출이 끝나지 않았다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @DeleteMapping("/api/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@Parameter(description = "게시글 id") @PathVariable Long id) {
        postDeletionService.delete(id);
    }

    @Operation(summary = "파일 원본", description = "올린 PDF 원본을 내려준다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공",
                    content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
                            schema = @Schema(type = "string", format = "binary"))),
            @ApiResponse(responseCode = "404", description = "`POST_FILE_NOT_FOUND`: 이 게시글의 파일이 아니다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @GetMapping("/api/posts/{postId}/files/{fileId}")
    public ResponseEntity<Resource> getFile(@Parameter(description = "게시글 id") @PathVariable Long postId,
            @Parameter(description = "파일 id") @PathVariable Long fileId) {
        StoredFile file = postFileService.getStored(postId, fileId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mime()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(file.originalName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new FileSystemResource(postFileStorage.resolve(file.storageKey())));
    }
}
