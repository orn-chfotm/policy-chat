package com.easypolicy.parsing.code;

import com.easypolicy.global.error.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum ParsingExceptionCode implements ExceptionCode {
    PARSING_FILE_NOT_PDF(HttpStatus.BAD_REQUEST, "PDF 파일만 올릴 수 있습니다."),
    PARSING_JOB_NOT_FOUND(HttpStatus.NOT_FOUND, "텍스트 추출 작업을 찾을 수 없습니다."),
    PARSING_JOB_NOT_FAILED(HttpStatus.CONFLICT, "실패한 추출 작업만 다시 시도할 수 있습니다.");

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
