package com.easypolicy.board.dto;

import com.easypolicy.board.domain.Board;
import com.easypolicy.board.domain.BoardStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 게시판 생성·조회 응답. */
public record BoardResponse(
        @Schema(description = "게시판 id", example = "1") Long id,
        @Schema(description = "게시판 이름", example = "복지규정") String name,
        @Schema(description = "게시판 상태", example = "ACTIVE") BoardStatus status,
        @Schema(description = "발행 중인 게시글 id. 없으면 null", example = "3") Long activePostId,
        @Schema(description = "생성 시각") Instant createdAt
) {
    public static BoardResponse from(Board board) {
        return new BoardResponse(board.getId(), board.getName(), board.getStatus(), board.getActivePostId(),
                board.getCreatedAt());
    }
}
