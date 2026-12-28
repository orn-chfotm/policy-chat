package com.easypolicy.parsing.extract;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * PDF 추출 설정. 값이 없거나 잘못되면 시작에 실패한다.
 *
 * @param maxPages 처리할 수 있는 최대 페이지 수
 * @param maxHeap 추출 프로세스의 최대 힙. {@code -Xmx}에 그대로 붙인다
 * @param timeout 추출 프로세스의 제한 시간
 * @param pollDelay 대기 작업을 확인하는 간격
 */
@Validated
@ConfigurationProperties("easy-policy.parsing")
public record ParsingProperties(
        @Positive int maxPages,
        @NotNull @Pattern(regexp = "[1-9][0-9]*[kKmMgGtT]?") String maxHeap,
        @NotNull @DurationMin(nanos = 1) Duration timeout,
        @NotNull @DurationMin(nanos = 1) Duration pollDelay) {
}
