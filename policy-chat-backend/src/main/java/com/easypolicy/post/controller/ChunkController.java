package com.easypolicy.post.controller;

import com.easypolicy.global.response.FailResponse;
import com.easypolicy.global.response.SuccessResponse;
import com.easypolicy.post.dto.ChunkTreeResponse;
import com.easypolicy.post.dto.ChunkTreeUpdateRequest;
import com.easypolicy.post.service.ChunkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "청크", description = "청크 트리와 연관 연결 편집")
@RestController
@RequiredArgsConstructor
public class ChunkController {

    private final ChunkService chunkService;

    @Operation(summary = "청크 트리 조회", description = "청크, 출처, 연관 연결을 조회한다. 부모 다음에 그 자식이 온다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "`POST_NOT_FOUND`: 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @GetMapping("/api/posts/{id}/chunks")
    public SuccessResponse<ChunkTreeResponse> get(@Parameter(description = "게시글 id") @PathVariable Long id) {
        return SuccessResponse.of(chunkService.get(id));
    }

    @Operation(summary = "청크 트리 저장", description = "작성 중인 게시글의 청크와 연관 연결 전체를 요청 내용으로 바꾼다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "저장 성공"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: 입력값이 올바르지 않다. "
                    + "`CHUNK_INVALID_TREE`: 부모가 없거나 순환한다. "
                    + "`CHUNK_NOT_IN_POST`: 이 게시글의 청크가 아니다. "
                    + "`CHUNK_INVALID_RELATION`: 연관 연결이 올바르지 않다. "
                    + "`CHUNK_INVALID_SOURCE`: 출처 파일이나 페이지가 올바르지 않다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "404", description = "`POST_UPDATE_FAILED`: 수정할 게시글이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "409", description = "`POST_NOT_DRAFT`: 작성 중인 게시글이 아니다. "
                    + "`POST_EDIT_CONFLICT`: 편집을 시작한 뒤에 글이 바뀌었다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PutMapping("/api/posts/{id}/chunks")
    public SuccessResponse<ChunkTreeResponse> update(@Parameter(description = "게시글 id") @PathVariable Long id,
            @Valid @RequestBody ChunkTreeUpdateRequest request) {
        return SuccessResponse.of(chunkService.update(id, request));
    }
}
