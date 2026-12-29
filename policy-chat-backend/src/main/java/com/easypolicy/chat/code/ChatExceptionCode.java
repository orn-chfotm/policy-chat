package com.easypolicy.chat.code;

import com.easypolicy.global.error.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum ChatExceptionCode implements ExceptionCode {
    CHAT_SELECTION_EXPIRED(HttpStatus.INTERNAL_SERVER_ERROR, ""),
    CHAT_BUSY(HttpStatus.INTERNAL_SERVER_ERROR, ""),
    CHAT_TIMEOUT(HttpStatus.INTERNAL_SERVER_ERROR, ""),
    CHAT_UNAVAILABLE(HttpStatus.INTERNAL_SERVER_ERROR, ""),
    CHAT_FILE_NOT_FOUND(HttpStatus.INTERNAL_SERVER_ERROR, "");

    private final HttpStatus status;
    private final String message;

    ChatExceptionCode(HttpStatus status, String message) {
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
