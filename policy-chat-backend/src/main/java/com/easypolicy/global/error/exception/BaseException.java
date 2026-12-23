package com.easypolicy.global.error.exception;

import com.easypolicy.global.error.code.ExceptionCode;

public abstract class BaseException extends RuntimeException {

    private final transient ExceptionCode exceptionCode;

    protected BaseException(ExceptionCode exceptionCode, Throwable cause) {
        super(exceptionCode.getCode(), cause);
        this.exceptionCode = exceptionCode;
    }

    public ExceptionCode getExceptionCode() {
        return exceptionCode;
    }
}
