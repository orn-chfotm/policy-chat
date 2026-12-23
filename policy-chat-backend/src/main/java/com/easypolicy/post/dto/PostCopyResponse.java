package com.easypolicy.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 게시글 전체 복제 응답. */
public record PostCopyResponse(
        @Schema(description = "새 게시글 id", example = "4") Long postId,
        @Schema(description = "새 청크 id") List<Long> chunkIds
) {
    public PostCopyResponse {
        chunkIds = List.copyOf(chunkIds);
    }
}
