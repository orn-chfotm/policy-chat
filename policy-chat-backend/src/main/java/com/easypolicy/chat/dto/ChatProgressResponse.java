package com.easypolicy.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code POST /api/chat/query}의 SSE {@code progress} 이벤트 data. */
public record ChatProgressResponse(
        @Schema(description = "진행 단계", example = "GENERATING") ChatStage stage) {
}
