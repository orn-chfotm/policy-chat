package com.easypolicy.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 토큰 예산 설정. 기본값 4000은 {@code RetrievalIntegrationTest}에서 실제 {@code application.yml}로 확인한다. */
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
}
