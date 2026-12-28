package com.easypolicy.chat.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 질문 응답 설정.
 *
 * @param contextTokens 모델에 줄 검색 원문의 토큰 예산. 양수여야 한다
 */
@ConfigurationProperties("easy-policy.chat")
public record ChatProperties(int contextTokens) {
    public ChatProperties {
        if (contextTokens <= 0) {
            throw new IllegalArgumentException("easy-policy.chat.context-tokens는 양수여야 한다");
        }
    }
}
