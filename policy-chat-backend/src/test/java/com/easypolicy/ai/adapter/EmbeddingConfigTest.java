package com.easypolicy.ai.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.ai.port.EmbeddingPort;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** yml 설정이 읽히는지와 주소가 없는 운영 설정의 시작 실패를 확인한다. */
@DisabledIfEnvironmentVariable(named = "OLLAMA_EMBEDDING_URL", matches = ".*")
class EmbeddingConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(EmbeddingConfig.class);

    @Test
    void localProfileRegistersPortWithDocumentedValues() {
        runner.withPropertyValues("spring.profiles.active=local").run(context -> {
            assertThat(context).hasSingleBean(EmbeddingPort.class);
            assertThat(context.getBean(EmbeddingPort.class).modelProfile()).isEqualTo(
                    "bge-m3@sha256:7907646426070047a77226ac3e684fbbe8410524f7b4a74d02837e43f2146bab/1024/v1");
            var properties = context.getBean(EmbeddingProperties.class);
            assertThat(properties.baseUrl()).isEqualTo("http://localhost:11434");
            assertThat(properties.timeout()).isEqualTo(Duration.ofMinutes(5));
            assertThat(context.getEnvironment().getProperty("spring.elasticsearch.socket-timeout")).isEqualTo("30s");
        });
    }

    @Test
    void prodProfileWithoutUrlFailsToStart() {
        runner.withPropertyValues("spring.profiles.active=prod").run(context -> assertThat(context).hasFailed());
    }
}
