package com.easypolicy.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.parsing.extract.ParsingProperties;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.validation.FieldError;

/** PDF 추출 설정. 컨테이너 없이 실제 설정 파일을 읽는다. */
class ParsingPropertiesTest {

    private static final Map<String, String> VALID = Map.of(
            "max-pages", "300",
            "max-heap", "512m",
            "timeout", "2m",
            "poll-delay", "1s");

    @Test
    void bindsValuesFromApplicationYml() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(Settings.class)
                .run(context -> assertThat(context.getBean(ParsingProperties.class)).isEqualTo(
                        new ParsingProperties(300, "512m", Duration.ofMinutes(2), Duration.ofSeconds(1))));
    }

    @ParameterizedTest
    @CsvSource({"max-pages, maxPages", "max-heap, maxHeap", "timeout, timeout", "poll-delay, pollDelay"})
    void failsToStartWhenKeyIsMissing(String key, String field) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.remove(key);

        assertRejected(values, field);
    }

    static Stream<String[]> invalidValues() {
        return Stream.of(
                new String[] {"max-pages", "0", "maxPages"},
                new String[] {"max-pages", "-1", "maxPages"},
                new String[] {"timeout", "0s", "timeout"},
                new String[] {"timeout", "-1s", "timeout"},
                new String[] {"poll-delay", "0s", "pollDelay"},
                new String[] {"poll-delay", "-1s", "pollDelay"},
                new String[] {"max-heap", "", "maxHeap"},
                new String[] {"max-heap", "${MISSING}", "maxHeap"},
                new String[] {"max-heap", "0m", "maxHeap"},
                new String[] {"max-heap", "512mb", "maxHeap"});
    }

    @ParameterizedTest
    @MethodSource("invalidValues")
    void failsToStartWithInvalidValue(String key, String value, String field) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.put(key, value);

        assertRejected(values, field);
    }

    @ParameterizedTest
    @CsvSource({"max-pages, 1", "timeout, 1ms", "poll-delay, 1ms", "max-heap, 512M", "max-heap, 1g",
            "max-heap, 524288k", "max-heap, 536870912"})
    void startsWithAllowedValue(String key, String value) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.put(key, value);

        runner(values).run(context -> assertThat(context).hasNotFailed().hasSingleBean(ParsingProperties.class));
    }

    /** 설정 파일을 읽지 않아 넘긴 값만 묶는다. */
    private static ApplicationContextRunner runner(Map<String, String> values) {
        return new ApplicationContextRunner()
                .withUserConfiguration(Settings.class)
                .withPropertyValues(values.entrySet().stream()
                        .map(entry -> "easy-policy.parsing." + entry.getKey() + "=" + entry.getValue())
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

    @EnableConfigurationProperties(ParsingProperties.class)
    static class Settings {
    }
}
