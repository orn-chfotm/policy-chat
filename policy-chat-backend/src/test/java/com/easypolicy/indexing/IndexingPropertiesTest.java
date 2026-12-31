package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.indexing.service.IndexingProperties;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.validation.FieldError;

/** 색인 설정의 필수값과 범위. 컨테이너 없이 확인한다. */
class IndexingPropertiesTest {

    private static final Map<String, String> VALID = Map.of(
            "poll-delay", "1s",
            "lease", "2m",
            "heartbeat", "30s",
            "external-retries", "3",
            "retry-delay", "1s",
            "max-attempts", "4",
            "embedding-batch-size", "4",
            "cleanup-delay", "5m",
            "cleanup-retry-delay", "5m");

    // 테스트 설정(config/application.yml)이 색인을 끄므로 main 설정 파일만 읽는다
    @Test
    void application_yml의_값으로_시작한다() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.config.location=classpath:/")
                .withUserConfiguration(Settings.class)
                .run(context -> assertThat(context.getBean(IndexingProperties.class)).isEqualTo(
                        new IndexingProperties(true, Duration.ofSeconds(1), Duration.ofMinutes(2),
                                Duration.ofSeconds(30), 3, Duration.ofSeconds(1), 4, 4, Duration.ofMinutes(5),
                                Duration.ofMinutes(5))));
    }

    @Test
    void enabled가_없으면_켜진다() {
        runner(VALID).run(context ->
                assertThat(context.getBean(IndexingProperties.class).enabled()).isTrue());
    }

    @ParameterizedTest
    @CsvSource({
            "poll-delay, pollDelay",
            "lease, lease",
            "heartbeat, heartbeat",
            "external-retries, externalRetries",
            "retry-delay, retryDelay",
            "max-attempts, maxAttempts",
            "embedding-batch-size, embeddingBatchSize",
            "cleanup-delay, cleanupDelay",
            "cleanup-retry-delay, cleanupRetryDelay"
    })
    void 키가_없으면_시작에_실패한다(String key, String field) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.remove(key);

        assertRejected(values, field);
    }

    @ParameterizedTest
    @CsvSource({
            "poll-delay, 0s, pollDelay",
            "poll-delay, -1s, pollDelay",
            "heartbeat, 0s, heartbeat",
            "heartbeat, -1s, heartbeat",
            "retry-delay, 0s, retryDelay",
            "retry-delay, -1s, retryDelay",
            "cleanup-delay, 0s, cleanupDelay",
            "cleanup-delay, -1s, cleanupDelay",
            "cleanup-retry-delay, 0s, cleanupRetryDelay",
            "cleanup-retry-delay, -1s, cleanupRetryDelay",
            "external-retries, -1, externalRetries",
            "max-attempts, 0, maxAttempts",
            "max-attempts, -1, maxAttempts",
            "embedding-batch-size, 0, embeddingBatchSize",
            "embedding-batch-size, -1, embeddingBatchSize"
    })
    void 범위를_벗어나면_시작에_실패한다(String key, String value, String field) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.put(key, value);

        assertRejected(values, field);
    }

    // lease가 heartbeat 이하가 되므로 어느 검사에 걸리는지는 정하지 않는다
    @ParameterizedTest
    @CsvSource({"0s", "-1s"})
    void lease가_0_이하면_시작에_실패한다(String value) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.put("lease", value);

        runner(values).run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @CsvSource({"2m", "3m"})
    void heartbeat가_lease보다_짧지_않으면_시작에_실패한다(String heartbeat) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.put("heartbeat", heartbeat);

        runner(values).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause()
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("heartbeat");
        });
    }

    @ParameterizedTest
    @CsvSource({
            "poll-delay, 1ms",
            "heartbeat, 1ms",
            "heartbeat, 119999ms",
            "retry-delay, 1ms",
            "cleanup-delay, 1ms",
            "cleanup-retry-delay, 1ms",
            "external-retries, 0",
            "max-attempts, 1",
            "embedding-batch-size, 1"
    })
    void 경계값으로_시작한다(String key, String value) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.put(key, value);

        runner(values).run(context -> assertThat(context).hasNotFailed().hasSingleBean(IndexingProperties.class));
    }

    /** 설정 파일을 읽지 않아 넘긴 값만 묶는다. */
    private static ApplicationContextRunner runner(Map<String, String> values) {
        return new ApplicationContextRunner()
                .withUserConfiguration(Settings.class)
                .withPropertyValues(values.entrySet().stream()
                        .map(entry -> "easy-policy.indexing." + entry.getKey() + "=" + entry.getValue())
                        .toArray(String[]::new));
    }

    private static void assertRejected(Map<String, String> values, String field) {
        runner(values).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause()
                    .isInstanceOfSatisfying(BindValidationException.class, failure ->
                            assertThat(failure.getValidationErrors().getAllErrors())
                                    .extracting(error -> ((FieldError) error).getField())
                                    .containsExactly(field));
        });
    }

    @EnableConfigurationProperties(IndexingProperties.class)
    static class Settings {
    }
}
