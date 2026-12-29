package com.easypolicy.chat.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.List;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 질문 응답 설정. 값이 없거나 잘못되면 시작에 실패한다.
 *
 * @param contextTokens 모델에 줄 검색 원문의 토큰 예산
 * @param minVectorScore 벡터 검색 1위의 점수가 이보다 낮으면 모델을 부르지 않는다
 * @param concurrency 동시에 처리하는 질문 수. Ollama의 {@code OLLAMA_NUM_PARALLEL}을 넘지 않게 한다
 * @param queue 차례를 기다리는 질문의 대기열
 * @param allowedOrigins 채팅 API를 부를 수 있는 사이트의 출처({@code http(s)://host[:port]}). 비면 모두 거절한다
 */
@Validated
@ConfigurationProperties("easy-policy.chat")
public record ChatProperties(
        @Positive int contextTokens,
        @NotNull @DecimalMin("0") @DecimalMax("1") Double minVectorScore,
        @Positive int concurrency,
        @NotNull @Valid Queue queue,
        @NotNull List<@NotNull @Pattern(regexp = ChatProperties.ORIGIN, message = "http 출처여야 한다") String>
                allowedOrigins) {

    static final String ORIGIN = "https?://(\\[[0-9A-Fa-f:.]+\\]|[A-Za-z0-9._-]+)(:[0-9]{1,5})?";

    public ChatProperties {
        // null은 @NotNull에 맡긴다
        allowedOrigins = allowedOrigins == null ? null : List.copyOf(allowedOrigins);
    }

    /**
     * @param capacity 대기할 수 있는 질문 수
     * @param waitTimeout 차례를 기다리는 제한 시간
     */
    public record Queue(@Positive int capacity, @NotNull @DurationMin(inclusive = false) Duration waitTimeout) {
    }
}
