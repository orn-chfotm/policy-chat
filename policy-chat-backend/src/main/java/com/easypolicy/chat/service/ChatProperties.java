package com.easypolicy.chat.service;

import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 질문 응답 설정. 값이 없거나 잘못되면 시작에 실패한다.
 *
 * @param contextTokens 모델에 줄 검색 원문의 토큰 예산
 */
@Validated
@ConfigurationProperties("easy-policy.chat")
public record ChatProperties(
        @Positive int contextTokens,
        Double minVectorScore,
        int concurrency,
        Queue queue,
        List<String> allowedOrigins) {

    public record Queue(int capacity, Duration waitTimeout) {
    }
}
