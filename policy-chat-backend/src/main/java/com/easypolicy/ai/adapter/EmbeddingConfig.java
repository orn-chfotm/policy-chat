package com.easypolicy.ai.adapter;

import com.easypolicy.ai.port.EmbeddingPort;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 임베딩 port Bean 등록. 답변 생성과 endpoint가 달라 직접 등록한다. */
@Configuration
@EnableConfigurationProperties(EmbeddingProperties.class)
public class EmbeddingConfig {

    @Bean
    EmbeddingPort embeddingPort(EmbeddingProperties properties) {
        return new OllamaEmbeddingAdapter(properties);
    }
}
