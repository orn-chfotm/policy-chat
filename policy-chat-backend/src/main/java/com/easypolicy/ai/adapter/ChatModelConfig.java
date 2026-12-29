package com.easypolicy.ai.adapter;

import com.easypolicy.ai.port.ChatPort;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 답변 모델 port Bean 등록. 임베딩과 endpoint가 달라 직접 등록한다. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ChatModelProperties.class)
public class ChatModelConfig {

    @Bean
    ChatPort chatPort(ChatModelProperties properties) {
        return new OllamaChatAdapter(properties);
    }
}
