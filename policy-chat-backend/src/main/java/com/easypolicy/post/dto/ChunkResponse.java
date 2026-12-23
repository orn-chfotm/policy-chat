package com.easypolicy.post.dto;

import com.easypolicy.post.domain.ChunkType;
import com.easypolicy.post.domain.PostChunk;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** 청크 하나. */
public record ChunkResponse(
        @Schema(description = "청크 id", example = "25") Long id,
        @Schema(description = "부모 청크 id. 최상위는 null", example = "24") Long parentId,
        @Schema(description = "같은 부모 안의 순서. 0부터", example = "0") int sortOrder,
        @Schema(description = "청크 유형", example = "CONTENT") ChunkType type,
        @Schema(description = "제목", example = "연차휴가") String title,
        @Schema(description = "본문") String content,
        @Schema(description = "조항 번호", example = "제25조") String clauseNo,
        @Schema(description = "시행 시작일", example = "2026-01-01") LocalDate effectiveFrom,
        @Schema(description = "시행 종료일") LocalDate effectiveTo,
        @Schema(description = "출처") List<ChunkSourceResponse> sources
) {
    public ChunkResponse {
        sources = List.copyOf(sources);
    }

    public static ChunkResponse of(PostChunk chunk, List<ChunkSourceResponse> sources) {
        return new ChunkResponse(chunk.getId(), chunk.getParentId(), chunk.getSortOrder(), chunk.getType(),
                chunk.getTitle(), chunk.getContent(), chunk.getClauseNo(), chunk.getEffectiveFrom(),
                chunk.getEffectiveTo(), sources);
    }
}
