package com.easypolicy.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;

/** 게시글 승인 요청. */
public record PostApproveRequest(
        @Schema(description = "검수한 화면이 조회한 수정 시각. 그 뒤에 바뀌었으면 409")
        @NotNull(message = "수정 시각이 필요합니다.")
        Instant updatedAt
) {
}
