package com.easypolicy.post.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 청크 저장 요청의 PDF 출처. */
public record ChunkSourceRequest(
        @Schema(description = "파일 id", example = "7")
        @NotNull(message = "출처 파일이 필요합니다.")
        Long fileId,

        @Schema(description = "시작 페이지", example = "3")
        @NotNull(message = "출처의 시작 페이지가 필요합니다.")
        @Positive(message = "페이지는 1 이상이어야 합니다.")
        Integer pageStart,

        @Schema(description = "끝 페이지", example = "4")
        @NotNull(message = "출처의 끝 페이지가 필요합니다.")
        Integer pageEnd
) {
    @Schema(hidden = true)
    @AssertTrue(message = "끝 페이지는 시작 페이지보다 앞설 수 없습니다.")
    public boolean isPageRangeValid() {
        return pageStart == null || pageEnd == null || pageStart <= pageEnd;
    }
}
