package com.easypolicy.post.dto;

import com.easypolicy.post.domain.PostFile;
import io.swagger.v3.oas.annotations.media.Schema;

/** 게시글에 올린 원본 파일. */
public record PostFileResponse(
        @Schema(description = "파일 id", example = "7") Long id,
        @Schema(description = "올린 파일 이름", example = "복지규정.pdf") String originalName,
        @Schema(description = "페이지 수. 텍스트 추출이 끝나기 전에는 null", example = "24") Integer pageCount
) {
    public static PostFileResponse from(PostFile file) {
        return new PostFileResponse(file.getId(), file.getOriginalName(), file.getPageCount());
    }
}
