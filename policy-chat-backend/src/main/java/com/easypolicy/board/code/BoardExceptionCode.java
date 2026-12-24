package com.easypolicy.board.code;

import com.easypolicy.global.error.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum BoardExceptionCode implements ExceptionCode {
    BOARD_NOT_FOUND(HttpStatus.NOT_FOUND, "게시판을 찾을 수 없습니다.");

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
