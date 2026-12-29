package com.easypolicy.global.error.code;

import org.springframework.http.HttpStatus;

public interface ExceptionCode {

    HttpStatus getStatus();

    String getCode();

    String getMessage();

    /** 혼잡처럼 정상적인 거절인지. 상태 코드가 5xx여도 stack trace 없이 WARN으로 남긴다. */
    default boolean isRoutineRejection() {
        return false;
    }
}
