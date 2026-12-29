package com.easypolicy.chat.controller;

import com.easypolicy.chat.service.ChatProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 질문 API만 설정한 채팅 주소에 연다. 쿠키는 허용하지 않는다. */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class ChatCorsConfig implements WebMvcConfigurer {

    private final ChatProperties properties;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/chat/query")
                .allowedOrigins(properties.allowedOrigins().toArray(String[]::new))
                .allowedMethods("POST")
                .allowedHeaders(HttpHeaders.CONTENT_TYPE)
                .allowCredentials(false);
    }
}
