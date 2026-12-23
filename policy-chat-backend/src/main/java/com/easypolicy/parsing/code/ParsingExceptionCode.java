package com.easypolicy.parsing.code;

import com.easypolicy.global.error.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum ParsingExceptionCode implements ExceptionCode {
    PARSING_FILE_NOT_PDF(HttpStatus.BAD_REQUEST, "PDF 파일만 올릴 수 있습니다.");

    private final HttpStatus status;
    private final String message;

    ParsingExceptionCode(HttpStatus status, String message) {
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
