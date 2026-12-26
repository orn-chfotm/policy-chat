package com.easypolicy.indexing.code;

import com.easypolicy.global.error.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum IndexingExceptionCode implements ExceptionCode {
    INDEXING_JOB_NOT_FOUND(HttpStatus.NOT_FOUND, "색인 작업을 찾을 수 없습니다."),
    INDEXING_JOB_NOT_FAILED(HttpStatus.CONFLICT, "실패한 색인 작업만 다시 시도할 수 있습니다."),
    INDEXING_JOB_NOT_IN_PROGRESS(HttpStatus.CONFLICT, "진행 중인 색인 작업만 실패로 끝낼 수 있습니다."),
    INDEXING_JOB_IN_PROGRESS(HttpStatus.CONFLICT, "이 게시판에서 다른 색인 작업이 진행 중입니다. 끝난 뒤 다시 시도해주세요.");

    private final HttpStatus status;
    private final String message;

    IndexingExceptionCode(HttpStatus status, String message) {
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
