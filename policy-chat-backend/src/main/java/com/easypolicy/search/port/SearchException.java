package com.easypolicy.search.port;

/** 검색 인덱스 호출의 실패. message에는 규정 본문과 ES 응답의 reason을 넣지 않는다. */
public class SearchException extends RuntimeException {

    public enum Reason {
        /** 연결 실패, 시간 초과, 429, 5xx. 다시 시도할 수 있다 */
        UNAVAILABLE,
        /** 다시 시도해도 같은 결과인 거절 */
        REJECTED,
        /** 인덱스의 모델 profile이 요청한 것과 다르다 */
        PROFILE_MISMATCH
    }

    private final Reason reason;

    public SearchException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
