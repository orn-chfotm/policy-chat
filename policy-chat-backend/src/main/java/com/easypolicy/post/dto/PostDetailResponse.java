package com.easypolicy.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 게시글 단건 응답. */
public record PostDetailResponse(
        @Schema(description = "게시글") PostResponse post,
        @Schema(description = "올린 파일. 올린 순서") List<PostFileResponse> files
) {
    public PostDetailResponse {
        files = List.copyOf(files);
    }
}
