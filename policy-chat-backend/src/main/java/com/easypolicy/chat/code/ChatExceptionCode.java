package com.easypolicy.chat.code;

import com.easypolicy.global.error.code.ExceptionCode;
import org.springframework.http.HttpStatus;

public enum ChatExceptionCode implements ExceptionCode {
    CHAT_SELECTION_EXPIRED(HttpStatus.CONFLICT, "그 사이 규정이 바뀌었습니다. 다시 질문해주세요."),
    CHAT_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "질문이 많아 지금은 답할 수 없습니다. 잠시 후 다시 시도해주세요."),
    CHAT_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "답변을 만드는 데 시간이 너무 오래 걸립니다. 잠시 후 다시 시도해주세요."),
    CHAT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "지금은 답변할 수 없습니다. 잠시 후 다시 시도해주세요."),
    CHAT_FILE_NOT_FOUND(HttpStatus.NOT_FOUND, "파일을 찾을 수 없습니다. 규정이 바뀌었을 수 있습니다.");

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

    @Override
    public boolean isRoutineRejection() {
        return this == CHAT_BUSY;
    }
}
