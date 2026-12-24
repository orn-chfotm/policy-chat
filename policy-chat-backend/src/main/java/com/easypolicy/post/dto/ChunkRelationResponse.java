package com.easypolicy.post.dto;

import com.easypolicy.post.domain.ChunkRelation;
import com.easypolicy.post.domain.RelationType;
import io.swagger.v3.oas.annotations.media.Schema;

/** 청크의 연관 연결. */
public record ChunkRelationResponse(
        @Schema(description = "연결을 시작하는 청크 id", example = "25") Long sourceChunkId,
        @Schema(description = "함께 읽을 청크 id", example = "24") Long targetChunkId,
        @Schema(description = "연결 종류", example = "COMMON") RelationType relationType
) {
    public static ChunkRelationResponse from(ChunkRelation relation) {
        return new ChunkRelationResponse(relation.getSourceChunkId(), relation.getTargetChunkId(),
                relation.getRelationType());
    }
}
