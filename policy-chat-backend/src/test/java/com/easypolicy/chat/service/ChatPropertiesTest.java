package com.easypolicy.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 토큰 예산 설정. 프로파일별 값은 실제 설정 파일로 확인한다. */
class ChatPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ChatConfig.class);

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void 토큰_예산이_양수가_아니면_시작에_실패한다(String value) {
        runner.withPropertyValues("easy-policy.chat.context-tokens=" + value)
                .run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 4000})
    void 양수면_그_값으로_시작한다(int value) {
        runner.withPropertyValues("easy-policy.chat.context-tokens=" + value)
                .run(context -> assertThat(context.getBean(ChatProperties.class).contextTokens()).isEqualTo(value));
    }

    @Test
    void 토큰_예산_값이_없으면_시작에_실패한다() {
        runner.run(context -> assertThat(context).hasFailed());
    }

    // 테스트 설정(config/application.yml)의 4000도 함께 읽혀, 프로파일별 파일이 우선하는지 드러난다
    @ParameterizedTest
    @CsvSource({"local, 2500", "prod, 4000"})
    void 프로파일의_설정_파일_값이_묶인다(String profile, int expected) {
        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=" + profile)
                .run(context -> assertThat(context.getBean(ChatProperties.class).contextTokens()).isEqualTo(expected));
    }

    // 운영 값이 빠져도 테스트 설정의 4000에 가려지지 않게 main 설정 파일만 읽는다
    @Test
    void 운영은_테스트_설정_없이_main_설정_파일만으로_4000이다() {
        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=prod", "spring.config.location=classpath:/")
                .run(context -> assertThat(context.getBean(ChatProperties.class).contextTokens()).isEqualTo(4000));
    }
}
