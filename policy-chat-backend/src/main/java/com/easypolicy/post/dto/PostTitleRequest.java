package com.easypolicy.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** 게시글 제목 수정 요청. */
public record PostTitleRequest(
        @Schema(description = "게시글 제목", example = "2026년 복지규정")
        @NotBlank(message = "제목을 입력해주세요.")
        @Size(max = 200, message = "제목은 {max}자까지 입력할 수 있습니다.")
        String title,

        @Schema(description = "조회할 때 받은 수정 시각. 그 뒤에 바뀌었으면 409")
        @NotNull(message = "수정 시각이 필요합니다.")
        Instant updatedAt
) {
    public PostTitleRequest {
        title = title == null ? null : title.strip();
    }
}
