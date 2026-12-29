package com.easypolicy.indexing.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 색인 Worker 설정.
 *
 * @param enabled 스케줄 실행 여부
 * @param pollDelay 대기 작업을 확인하는 간격
 * @param lease 작업 소유 기간
 * @param heartbeat 소유 기간을 늘리는 간격
 * @param externalRetries 외부 호출의 일시 오류를 최초 호출 뒤 다시 부르는 최대 횟수
 * @param retryDelay 첫 재시도 전 대기. 재시도할 때마다 두 배가 된다
 * @param maxAttempts 한 작업을 가져가 실행하는 최대 횟수(최초 포함)
 * @param embeddingBatchSize 한 번에 임베딩하는 청크 수
 * @param cleanupDelay 전환한 이전 글을 지우기까지의 시간
 * @param cleanupRetryDelay 정리에 실패했을 때 다시 시도하기까지의 시간
 */
@ConfigurationProperties("easy-policy.indexing")
public record IndexingProperties(@DefaultValue("true") boolean enabled, Duration pollDelay, Duration lease,
        Duration heartbeat, int externalRetries, Duration retryDelay, int maxAttempts, int embeddingBatchSize,
        Duration cleanupDelay, Duration cleanupRetryDelay) {
}
