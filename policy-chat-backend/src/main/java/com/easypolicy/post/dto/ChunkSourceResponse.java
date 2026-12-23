package com.easypolicy.post.dto;

import com.easypolicy.post.domain.PostChunkSource;
import com.easypolicy.post.domain.SourceKind;
import io.swagger.v3.oas.annotations.media.Schema;

/** 청크의 출처. */
public record ChunkSourceResponse(
        @Schema(description = "출처 종류", example = "PDF") SourceKind sourceKind,
        @Schema(description = "파일 id. 직접 입력이면 null", example = "7") Long fileId,
        @Schema(description = "시작 페이지. 직접 입력이면 null", example = "3") Integer pageStart,
        @Schema(description = "끝 페이지. 직접 입력이면 null", example = "4") Integer pageEnd
) {
    public static ChunkSourceResponse from(PostChunkSource source) {
        return new ChunkSourceResponse(source.getSourceKind(), source.getFileId(), source.getPageStart(),
                source.getPageEnd());
    }
}
