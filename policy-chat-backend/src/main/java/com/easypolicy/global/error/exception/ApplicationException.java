package com.easypolicy.global.error.exception;

import com.easypolicy.global.error.code.ExceptionCode;

public class ApplicationException extends BaseException {

    public ApplicationException(ExceptionCode exceptionCode) {
        super(exceptionCode, null);
    }

    public ApplicationException(ExceptionCode exceptionCode, Throwable cause) {
        super(exceptionCode, cause);
    }
}
