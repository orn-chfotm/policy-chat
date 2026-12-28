package com.easypolicy.parsing.extract;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * PDF 추출 설정.
 *
 * @param maxPages 처리할 수 있는 최대 페이지 수
 * @param maxHeap 추출 프로세스의 최대 힙. {@code -Xmx}에 그대로 붙인다
 * @param timeout 추출 프로세스의 제한 시간
 * @param pollDelay 대기 작업을 확인하는 간격
 */
@ConfigurationProperties("easy-policy.parsing")
public record ParsingProperties(int maxPages, String maxHeap, Duration timeout, Duration pollDelay) {
}
