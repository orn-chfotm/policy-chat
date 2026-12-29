package com.easypolicy.ai.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.ai.port.ChatPort;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 답변 모델 설정의 프로파일별 값과 검사. */
@DisabledIfEnvironmentVariable(named = "OLLAMA_LLM_URL", matches = ".*")
class ChatModelConfigTest {

    private final ApplicationContextRunner empty = new ApplicationContextRunner()
            .withUserConfiguration(ChatModelConfig.class);
    private final ApplicationContextRunner runner = empty.withPropertyValues(
            "easy-policy.ai.chat.base-url=http://localhost:1",
            "easy-policy.ai.chat.model=qwen3.5:4b",
            "easy-policy.ai.chat.num-ctx=4096",
            "easy-policy.ai.chat.num-predict=400",
            "easy-policy.ai.chat.timeout=5m");
    /** 테스트 설정에 가려지지 않게 main 설정 파일만 읽는다. */
    private final ApplicationContextRunner files = empty
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withPropertyValues("spring.config.location=classpath:/");

    @Test
    void 로컬_설정_파일_값이_묶인다() {
        files.withPropertyValues("spring.profiles.active=local").run(context -> {
            assertThat(context).hasSingleBean(ChatPort.class);
            assertThat(context.getBean(ChatModelProperties.class)).isEqualTo(new ChatModelProperties(
                    "http://localhost:11434", "qwen3.5:4b", 4096, 400, Duration.ofMinutes(5)));
        });
    }

    @Test
    void 운영_설정_파일_값이_묶인다() {
        files.withPropertyValues("spring.profiles.active=prod", "OLLAMA_LLM_URL=http://ollama-llm:11434")
                .run(context -> assertThat(context.getBean(ChatModelProperties.class)).isEqualTo(
                        new ChatModelProperties("http://ollama-llm:11434", "qwen3.5:9b", 8192, 400,
                                Duration.ofSeconds(60))));
    }

    @Test
    void 운영에서_주소가_없으면_시작에_실패한다() {
        files.withPropertyValues("spring.profiles.active=prod")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("baseUrl"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "base-url=", "base-url=${OLLAMA_LLM_URL}", "base-url=localhost:11434", "model=", "num-ctx=0",
            "num-predict=0", "timeout=0s", "timeout=-1s"
    })
    void 잘못된_값이면_시작에_실패한다(String property) {
        runner.withPropertyValues("easy-policy.ai.chat." + property)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 올바른_값이면_시작한다() {
        runner.run(context -> assertThat(context).hasSingleBean(ChatPort.class));
    }
}
