package com.easypolicy.ai.adapter;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 임베딩 Ollama 설정. {@code baseUrl}은 환경마다 다르고 모델과 digest는 모든 환경에서 같다. */
@ConfigurationProperties("easy-policy.ai.embedding")
public record EmbeddingProperties(String baseUrl, String model, String digest, Duration timeout) {
}
