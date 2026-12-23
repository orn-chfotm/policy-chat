package com.easypolicy.board.dto;

import com.easypolicy.board.domain.Board;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 게시판 생성 요청. */
public record BoardCreateRequest(
        @Schema(description = "게시판 이름", example = "복지규정")
        @NotBlank(message = "게시판 이름을 입력해주세요.")
        @Size(max = 100, message = "게시판 이름은 {max}자까지 입력할 수 있습니다.")
        String name
) {
    public BoardCreateRequest {
        name = name == null ? null : name.strip();
    }

    public Board toEntity() {
        return Board.create(name);
    }
}
