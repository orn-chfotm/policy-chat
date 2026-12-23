package com.easypolicy.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 청크 트리 조회·저장 응답. */
public record ChunkTreeResponse(
        @Schema(description = "게시글 수정 시각. 저장할 때 그대로 보낸다") Instant updatedAt,
        @Schema(description = "청크 전체. 부모 다음에 그 자식이 오는 순서") List<ChunkResponse> chunks,
        @Schema(description = "연관 연결 전체") List<ChunkRelationResponse> relations
) {
    public ChunkTreeResponse {
        chunks = List.copyOf(chunks);
        relations = List.copyOf(relations);
    }
}
