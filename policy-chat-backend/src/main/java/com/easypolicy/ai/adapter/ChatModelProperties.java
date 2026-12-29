package com.easypolicy.ai.adapter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 답변 생성 Ollama 설정. 값이 없거나 잘못되면 시작에 실패한다.
 *
 * @param numCtx 모델의 입력과 출력을 합친 토큰 한도
 * @param numPredict 출력 토큰 한도. 넘으면 답이 잘린다
 * @param timeout 호출 하나의 제한 시간. 응답 본문 수신까지다
 */
@Validated
@ConfigurationProperties("easy-policy.ai.chat")
public record ChatModelProperties(
        @NotNull @Pattern(regexp = "https?://[^\\s${}]+", message = "http 주소여야 한다") String baseUrl,
        @NotBlank String model,
        @Positive int numCtx,
        @Positive int numPredict,
        @NotNull @DurationMin(inclusive = false) Duration timeout) {
}
