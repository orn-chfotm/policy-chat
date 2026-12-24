package com.easypolicy.ai.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.easypolicy.ai.port.EmbeddingException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 실제 Ollama를 부른다. {@code OLLAMA_TEST_URL}을 지정할 때만 실행한다.
 * Ollama 버전을 올리면 한도 초과 오류 문구를 이 테스트로 다시 확인한다.
 */
@EnabledIfEnvironmentVariable(named = "OLLAMA_TEST_URL", matches = ".+")
class OllamaEmbeddingLiveTest {

    private static final String SENTENCE = "직원은 연차휴가를 사용하려면 사전에 부서장의 승인을 받아야 한다. ";

    private final OllamaEmbeddingAdapter adapter = new OllamaEmbeddingAdapter(new EmbeddingProperties(
            System.getenv("OLLAMA_TEST_URL"), "bge-m3",
            "7907646426070047a77226ac3e684fbbe8410524f7b4a74d02837e43f2146bab", Duration.ofMinutes(5)));

    @Test
    void installedModelMatchesConfiguredProfile() {
        assertThat(adapter.fetchModelProfile()).isEqualTo(adapter.modelProfile());
    }

    @Test
    void embedsShortInput() {
        assertThat(adapter.embed(List.of("연차휴가를 사용하려면?"))).singleElement()
                .satisfies(vector -> assertThat(vector).hasSize(1024));
    }

    /** Ollama 기본 num_batch(2,048)를 넘고 모델 한도(8,192) 안인 입력. 약 8,000자다. */
    @Test
    void embedsInputOverDefaultBatch() {
        assertThat(adapter.embed(List.of(SENTENCE.repeat(200)))).singleElement()
                .satisfies(vector -> assertThat(vector).hasSize(1024));
    }

    @Test
    void inputOverContextLengthIsTooLong() {
        EmbeddingException thrown = catchThrowableOfType(EmbeddingException.class,
                () -> adapter.embed(List.of(SENTENCE.repeat(1200))));

        assertThat(thrown).isNotNull();
        assertThat(thrown.getReason()).isEqualTo(EmbeddingException.Reason.INPUT_TOO_LONG);
    }
}
