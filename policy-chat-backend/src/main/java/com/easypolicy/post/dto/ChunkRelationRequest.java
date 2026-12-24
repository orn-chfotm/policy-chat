package com.easypolicy.post.dto;

import com.easypolicy.post.domain.RelationType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 청크 저장 요청의 연관 연결 하나. */
public record ChunkRelationRequest(
        @Schema(description = "연결을 시작하는 청크의 key", example = "25")
        @NotBlank(message = "연결할 청크가 필요합니다.")
        String sourceKey,

        @Schema(description = "함께 읽을 청크의 key", example = "24")
        @NotBlank(message = "함께 읽을 청크를 선택해주세요.")
        String targetKey,

        @Schema(description = "연결 종류", example = "COMMON")
        @NotNull(message = "연결 종류를 선택해주세요.")
        RelationType relationType
) {
}
