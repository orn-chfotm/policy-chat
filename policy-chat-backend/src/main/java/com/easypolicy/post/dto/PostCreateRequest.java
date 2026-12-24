package com.easypolicy.post.dto;

import com.easypolicy.post.domain.Post;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 빈 게시글 등록 요청. */
public record PostCreateRequest(
        @Schema(description = "게시글 제목", example = "2026년 복지규정")
        @NotBlank(message = "제목을 입력해주세요.")
        @Size(max = 200, message = "제목은 {max}자까지 입력할 수 있습니다.")
        String title
) {
    public PostCreateRequest {
        title = title == null ? null : title.strip();
    }

    public Post toEntity(Long boardId) {
        return Post.draft(boardId, title);
    }
}
