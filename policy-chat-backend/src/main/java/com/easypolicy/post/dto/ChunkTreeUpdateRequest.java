package com.easypolicy.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;

/** 청크 트리 전체 저장 요청. */
public record ChunkTreeUpdateRequest(
        @Schema(description = "편집을 시작할 때 받은 수정 시각. 그 뒤에 바뀌었으면 409")
        @NotNull(message = "수정 시각이 필요합니다.")
        Instant updatedAt,

        @Schema(description = "청크 전체. 같은 부모의 청크는 이 목록의 순서대로 정렬한다. 빠진 기존 청크는 삭제한다")
        @NotNull(message = "청크 목록이 필요합니다.")
        List<@Valid @NotNull(message = "비어 있는 청크가 있습니다.") ChunkNodeRequest> chunks,

        @Schema(description = "연관 연결 전체. 빠진 기존 연결은 삭제한다")
        @NotNull(message = "연관 연결 목록이 필요합니다.")
        List<@Valid @NotNull(message = "비어 있는 연결이 있습니다.") ChunkRelationRequest> relations
) {
    public ChunkTreeUpdateRequest {
        chunks = chunks == null ? null : List.copyOf(chunks);
        relations = relations == null ? null : List.copyOf(relations);
    }
}
