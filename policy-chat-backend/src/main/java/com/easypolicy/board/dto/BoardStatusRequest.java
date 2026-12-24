package com.easypolicy.board.dto;

import com.easypolicy.board.domain.BoardStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** 게시판 상태 변경 요청. */
public record BoardStatusRequest(
        @Schema(description = "바꿀 상태", example = "INACTIVE")
        @NotNull(message = "게시판 상태를 선택해주세요.")
        BoardStatus status
) {
}
