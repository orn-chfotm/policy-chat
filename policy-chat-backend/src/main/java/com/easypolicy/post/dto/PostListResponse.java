package com.easypolicy.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 게시판의 게시글 목록 응답. */
public record PostListResponse(
        @Schema(description = "발행 중인 게시글 id. 없으면 null", example = "3") Long activePostId,
        @Schema(description = "게시글 목록. 최근에 만든 글이 먼저다") List<PostResponse> posts
) {
    public PostListResponse {
        posts = List.copyOf(posts);
    }
}
