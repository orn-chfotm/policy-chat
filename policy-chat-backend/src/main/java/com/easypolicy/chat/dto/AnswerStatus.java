package com.easypolicy.chat.dto;

/** 답변 상태. */
public enum AnswerStatus {
    ANSWERED(null),
    NO_EVIDENCE("발행된 규정에서 답을 찾지 못했습니다. 담당 부서에 문의해주세요."),
    CONFLICT("규정의 내용이 서로 달라 답을 정할 수 없습니다. 아래 근거를 확인하고 담당 부서에 문의해주세요."),
    NEEDS_CLARIFICATION("어느 항목을 물으셨나요? 하나를 골라주세요.");

    private final String message;

    AnswerStatus(String message) {
        this.message = message;
    }

    /** 상태별 고정 안내 문장. 답이 있는 {@code ANSWERED}는 null이다. */
    public String message() {
        return message;
    }
}
