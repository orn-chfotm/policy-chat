package com.easypolicy.chat.service;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 질문 응답의 설정과 시계. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ChatProperties.class)
public class ChatConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
