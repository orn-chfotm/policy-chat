package com.easypolicy.ai.adapter;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 답변 생성 Ollama 설정. */
@ConfigurationProperties("easy-policy.ai.chat")
public record ChatModelProperties(String baseUrl, String model, int numCtx, int numPredict, Duration timeout) {
}
