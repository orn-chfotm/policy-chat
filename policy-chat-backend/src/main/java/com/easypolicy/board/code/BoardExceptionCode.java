package com.easypolicy.board.code;

import com.easypolicy.global.error.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum BoardExceptionCode implements ExceptionCode {
    BOARD_NOT_FOUND(HttpStatus.NOT_FOUND, "게시판을 찾을 수 없습니다."),
    BOARD_UPDATE_FAILED(HttpStatus.NOT_FOUND, "수정할 게시판이 없습니다. 이미 삭제되었을 수 있습니다.");

    private final HttpStatus status;
    private final String message;

    BoardExceptionCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus getStatus() {
        return status;
    }

    @Override
    public String getCode() {
        return name();
    }

    @Override
    public String getMessage() {
        return message;
    }
}
