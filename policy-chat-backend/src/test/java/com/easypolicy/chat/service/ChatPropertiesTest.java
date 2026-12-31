package com.easypolicy.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 질문 응답 설정의 바인딩과 검사. 프로파일별 값은 실제 설정 파일로 확인한다. */
@DisabledIfEnvironmentVariable(named = "CHAT_ALLOWED_ORIGINS", matches = ".*")
class ChatPropertiesTest {

    private static final String[] VALID = {
            "easy-policy.chat.context-tokens=4000",
            "easy-policy.chat.min-vector-score=0.67",
            "easy-policy.chat.concurrency=1",
            "easy-policy.chat.queue.capacity=5",
            "easy-policy.chat.queue.wait-timeout=5m",
            "easy-policy.chat.allowed-origins=http://localhost:5173"
    };

    private final ApplicationContextRunner empty = new ApplicationContextRunner()
            .withUserConfiguration(ChatConfig.class);
    private final ApplicationContextRunner runner = empty.withPropertyValues(VALID);
    /** 설정 파일을 읽는 컨텍스트 */
    private final ApplicationContextRunner files = empty
            .withInitializer(new ConfigDataApplicationContextInitializer());

    @ParameterizedTest
    @ValueSource(strings = {
            "context-tokens=0", "context-tokens=-1",
            "min-vector-score=-0.01", "min-vector-score=1.01",
            "concurrency=0", "concurrency=-1",
            "queue.capacity=0",
            "queue.wait-timeout=0s", "queue.wait-timeout=-1s"
    })
    void 범위를_벗어난_값이면_시작에_실패한다(String property) {
        runner.withPropertyValues("easy-policy.chat." + property)
                .run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "context-tokens=1", "min-vector-score=0", "min-vector-score=1",
            "concurrency=1", "queue.capacity=1", "queue.wait-timeout=1ms"
    })
    void 경계값이면_시작한다(String property) {
        runner.withPropertyValues("easy-policy.chat." + property)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "context-tokens", "min-vector-score", "concurrency", "queue", "queue.capacity", "queue.wait-timeout",
            "allowed-origins"
    })
    void 값이_없으면_시작에_실패한다(String key) {
        String prefix = "easy-policy.chat." + key;
        String[] rest = Arrays.stream(VALID)
                .filter(value -> !value.startsWith(prefix + "=") && !value.startsWith(prefix + "."))
                .toArray(String[]::new);

        empty.withPropertyValues(rest).run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost", "https://chat.example.com", "http://127.0.0.1:5173", "https://chat.example.com:8443",
            "http://[::1]:5173"
    })
    void 주소_형식의_출처는_받는다(String origin) {
        runner.withPropertyValues("easy-policy.chat.allowed-origins=" + origin)
                .run(context -> assertThat(context.getBean(ChatProperties.class).allowedOrigins())
                        .containsExactly(origin));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "*", "${CHAT_ALLOWED_ORIGINS}", "http://${HOST}", "http://localhost:5173/", "http://localhost/chat",
            "http://*.example.com", "localhost:5173", "ftp://localhost", "http://", "http://localhost:",
            "http://localhost?a=1", "http://localhost:5173,*", "http://a,,http://b"
    })
    void 주소_형식이_아닌_출처는_시작에_실패한다(String origin) {
        runner.withPropertyValues("easy-policy.chat.allowed-origins=" + origin)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 로컬_설정_파일_값이_묶인다() {
        // 테스트 설정(config/application.yml)의 값도 함께 읽혀, 프로파일별 파일이 우선하는지 드러난다
        files.withPropertyValues("spring.profiles.active=local").run(context -> assertThat(context
                .getBean(ChatProperties.class)).isEqualTo(new ChatProperties(2500, 0.67, 1,
                new ChatProperties.Queue(5, Duration.ofMinutes(5)), List.of("http://localhost:5173"))));
    }

    // 운영 값이 빠져도 테스트 설정의 값에 가려지지 않게 main 설정 파일만 읽는다
    @Test
    void 운영_설정_파일_값이_묶인다() {
        files.withPropertyValues("spring.profiles.active=prod", "spring.config.location=classpath:/",
                        "CHAT_ALLOWED_ORIGINS=https://chat.example.com")
                .run(context -> assertThat(context.getBean(ChatProperties.class)).isEqualTo(new ChatProperties(4000,
                        0.67, 4, new ChatProperties.Queue(100, Duration.ofSeconds(60)),
                        List.of("https://chat.example.com"))));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"local", "prod"})
    void 환경_변수가_비면_빈_목록이다(String profile) {
        files.withPropertyValues("spring.profiles.active=" + profile, "CHAT_ALLOWED_ORIGINS=")
                .run(context -> assertThat(context.getBean(ChatProperties.class).allowedOrigins()).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "prod"})
    void 쉼표로_이은_환경_변수는_두_항목이다(String profile) {
        files.withPropertyValues("spring.profiles.active=" + profile,
                        "CHAT_ALLOWED_ORIGINS=https://a.example.com,http://localhost:5173")
                .run(context -> assertThat(context.getBean(ChatProperties.class).allowedOrigins())
                        .containsExactly("https://a.example.com", "http://localhost:5173"));
    }

    @Test
    void 운영에서_환경_변수가_없으면_시작에_실패한다() {
        files.withPropertyValues("spring.profiles.active=prod")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("allowedOrigins"));
    }
}
