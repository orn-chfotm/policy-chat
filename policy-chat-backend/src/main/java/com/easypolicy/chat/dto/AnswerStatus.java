package com.easypolicy.chat.dto;

/** 답변 상태. */
public enum AnswerStatus {
    ANSWERED, NO_EVIDENCE, CONFLICT, NEEDS_CLARIFICATION;

    /** 상태별 고정 안내 문장. 답이 있는 {@code ANSWERED}는 null이다. */
    public String message() {
        return null;
    }
}
