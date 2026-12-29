package com.easypolicy.chat.dto;

/** 답변 진행 단계. */
public enum ChatStage {
    /** 차례를 기다림 */
    QUEUED,
    /** 검색과 답변 생성 */
    GENERATING,
    /** 검증 */
    VERIFYING
}
