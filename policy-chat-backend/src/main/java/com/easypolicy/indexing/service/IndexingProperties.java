package com.easypolicy.indexing.service;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 색인 Worker 설정. 값이 없거나 잘못되면 시작에 실패한다.
 *
 * @param enabled 스케줄 실행 여부
 * @param pollDelay 대기 작업을 확인하는 간격
 * @param lease 작업 소유 기간
 * @param heartbeat 소유 기간을 늘리는 간격. {@code lease}보다 짧아야 한다
 * @param externalRetries 외부 호출의 일시 오류를 최초 호출 뒤 다시 부르는 최대 횟수
 * @param retryDelay 첫 재시도 전 대기. 재시도할 때마다 두 배가 된다
 * @param maxAttempts 한 작업을 가져가 실행하는 최대 횟수(최초 포함)
 * @param embeddingBatchSize 한 번에 임베딩하는 청크 수
 * @param cleanupDelay 전환한 이전 글을 지우기까지의 시간
 * @param cleanupRetryDelay 정리에 실패했을 때 다시 시도하기까지의 시간
 */
@Validated
@ConfigurationProperties("easy-policy.indexing")
public record IndexingProperties(
        @DefaultValue("true") boolean enabled,
        @NotNull @DurationMin(inclusive = false) Duration pollDelay,
        @NotNull @DurationMin(inclusive = false) Duration lease,
        @NotNull @DurationMin(inclusive = false) Duration heartbeat,
        // 0이 유효한 값이라 래퍼 타입으로 받아야 누락을 알 수 있다
        @NotNull @PositiveOrZero Integer externalRetries,
        @NotNull @DurationMin(inclusive = false) Duration retryDelay,
        @Positive int maxAttempts,
        @Positive int embeddingBatchSize,
        @NotNull @DurationMin(inclusive = false) Duration cleanupDelay,
        @NotNull @DurationMin(inclusive = false) Duration cleanupRetryDelay) {

    public IndexingProperties {
        // 생성자는 @NotNull 검사보다 먼저 실행된다. null은 @NotNull에 맡긴다
        if (lease != null && heartbeat != null && heartbeat.compareTo(lease) >= 0) {
            throw new IllegalArgumentException("easy-policy.indexing.heartbeat는 lease보다 짧아야 한다");
        }
    }
}
