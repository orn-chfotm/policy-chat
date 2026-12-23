package com.easypolicy.post.dto;

import com.easypolicy.post.domain.Post;
import com.easypolicy.post.domain.PostStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 게시글 등록·승인 응답과 목록의 한 건. */
public record PostResponse(
        @Schema(description = "게시글 id", example = "3") Long id,
        @Schema(description = "게시판 id", example = "1") Long boardId,
        @Schema(description = "복제한 원본 게시글 id. 복제한 글이 아니면 null", example = "2") Long sourcePostId,
        @Schema(description = "제목", example = "2026년 복지규정") String title,
        @Schema(description = "게시글 상태", example = "DRAFT") PostStatus status,
        @Schema(description = "승인 시각") Instant approvedAt,
        @Schema(description = "발행 시각") Instant publishedAt,
        @Schema(description = "생성 시각") Instant createdAt,
        @Schema(description = "수정 시각") Instant updatedAt
) {
    public static PostResponse from(Post post) {
        return new PostResponse(post.getId(), post.getBoardId(), post.getSourcePostId(), post.getTitle(),
                post.getStatus(), post.getApprovedAt(), post.getPublishedAt(), post.getCreatedAt(),
                post.getUpdatedAt());
    }
}
