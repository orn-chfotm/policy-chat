package com.easypolicy.ai.port;

/** 답변 모델 호출 실패. message와 cause에는 프롬프트, 질문, 모델 출력, 응답 본문을 넣지 않는다. */
public class ChatModelException extends RuntimeException {

    public enum Reason {
        /** 호출 제한 시간 초과 */
        TIMEOUT,
        /** 연결 실패, 429, 5xx */
        UNAVAILABLE,
        /** 그 밖의 4xx, 형식이 다른 응답 */
        INVALID,
        /** 호출한 스레드가 interrupt됨 */
        CANCELLED
    }

    private final Reason reason;

    public ChatModelException(Reason reason, String message) {
        this(reason, message, null);
    }

    public ChatModelException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
