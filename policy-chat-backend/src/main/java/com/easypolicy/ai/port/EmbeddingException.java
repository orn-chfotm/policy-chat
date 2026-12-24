package com.easypolicy.ai.port;

/** 임베딩 호출 실패. message에는 입력 본문과 Ollama 응답 본문을 넣지 않는다. */
public class EmbeddingException extends RuntimeException {

    public enum Reason {
        /** 입력이 모델 한도를 넘었다. 재시도하지 않는다. */
        INPUT_TOO_LONG,
        /** 응답 제한 시간 초과 */
        TIMEOUT,
        /** 연결 실패, 429, 5xx */
        UNAVAILABLE,
        /** 그 밖의 4xx, 모델 없음, 형식이 다른 응답. 재시도하지 않는다. */
        INVALID
    }

    private final Reason reason;

    public EmbeddingException(Reason reason, String message) {
        this(reason, message, null);
    }

    public EmbeddingException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
