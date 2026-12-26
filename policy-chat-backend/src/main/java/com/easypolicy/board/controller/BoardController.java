package com.easypolicy.board.controller;

import com.easypolicy.board.dto.BoardCreateRequest;
import com.easypolicy.board.dto.BoardResponse;
import com.easypolicy.board.dto.BoardStatusRequest;
import com.easypolicy.board.service.BoardService;
import com.easypolicy.global.response.FailResponse;
import com.easypolicy.global.response.SuccessResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "게시판", description = "게시판 생성·조회·상태 변경")
@RestController
@RequiredArgsConstructor
public class BoardController {

    private final BoardService boardService;

    @Operation(summary = "게시판 생성", description = "규정 유형별 게시판을 만든다.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "생성 성공"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: 입력값이 올바르지 않다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PostMapping("/api/boards")
    @ResponseStatus(HttpStatus.CREATED)
    public SuccessResponse<BoardResponse> create(@Valid @RequestBody BoardCreateRequest request) {
        return SuccessResponse.of(boardService.create(request));
    }

    @Operation(summary = "게시판 목록", description = "모든 게시판과 발행 중인 게시글 id를 만든 순서로 조회한다.")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "조회 성공"))
    @GetMapping("/api/boards")
    public SuccessResponse<List<BoardResponse>> getAll() {
        return SuccessResponse.of(boardService.getAll());
    }

    @Operation(summary = "게시판 상태 변경", description = "사용 여부만 바꾼다. 게시글과 챗봇 검색에는 영향을 주지 않는다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "변경 성공"),
            @ApiResponse(responseCode = "400", description = "`INVALID_INPUT`: 입력값이 올바르지 않다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class))),
            @ApiResponse(responseCode = "404", description = "`BOARD_UPDATE_FAILED`: 수정할 게시판이 없다.",
                    content = @Content(schema = @Schema(implementation = FailResponse.class)))
    })
    @PatchMapping("/api/boards/{id}")
    public SuccessResponse<BoardResponse> changeStatus(@Parameter(description = "게시판 id") @PathVariable Long id,
            @Valid @RequestBody BoardStatusRequest request) {
        return SuccessResponse.of(boardService.changeStatus(id, request));
    }
}
