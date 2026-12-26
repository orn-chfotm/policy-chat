package com.easypolicy.search.adapter;

import co.elastic.clients.transport.rest5_client.low_level.Rest5ClientBuilder;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.async.HttpAsyncClientBuilder;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchProperties;
import org.springframework.boot.elasticsearch.autoconfigure.Rest5ClientBuilderCustomizer;
import org.springframework.stereotype.Component;

/**
 * ES 클라이언트의 응답 제한 시간과 재시도를 정한다.
 *
 * <p>응답 대기에도 {@code spring.elasticsearch.socket-timeout}(기본 30초)을 적용한다. Elastic 클라이언트의 응답 대기
 * 기본값은 무제한이고 Spring Boot는 이 속성을 연결 설정에만 넣어, 그대로 두면 응답하지 않는 ES를 끝없이 기다린다.
 *
 * <p>HTTP 클라이언트의 자동 재시도는 끈다. 재시도는 호출하는 쪽이 횟수와 간격을 정해서 한다. 켜 두면 응답 제한
 * 시간이 있을 때 429·503을 한 번 더 보낸다.
 */
@Component
class ElasticsearchClientCustomizer implements Rest5ClientBuilderCustomizer {

    private final Duration timeout;

    ElasticsearchClientCustomizer(ElasticsearchProperties properties) {
        this.timeout = properties.getSocketTimeout();
    }

    @Override
    public void customize(Rest5ClientBuilder builder) {
        // builder 자체에서 바꿀 값은 없다
    }

    @Override
    public void customize(RequestConfig.Builder builder) {
        builder.setResponseTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public void customize(HttpAsyncClientBuilder builder) {
        builder.disableAutomaticRetries();
    }
}
