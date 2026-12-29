package com.easypolicy.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.easypolicy.post.service.PostFileStorage;
import com.easypolicy.post.service.StorageProperties;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.validation.FieldError;

/** 원본 파일 저장 설정. 컨테이너 없이 실제 설정 파일을 읽는다. */
class StoragePropertiesTest {

    private static final Map<String, String> VALID = Map.of(
            "path", "./data/files",
            "max-files-per-post", "10");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            // 실행할 때와 같은 변환기를 쓴다
            .withInitializer(context -> context.getBeanFactory()
                    .setConversionService(ApplicationConversionService.getSharedInstance()))
            .withUserConfiguration(Settings.class, ValuePath.class);

    @Test
    void bindsDefaultsFromApplicationYml() {
        assumeTrue(System.getenv("FILE_STORAGE_PATH") == null);

        runner.run(context -> {
            StorageProperties properties = context.getBean(StorageProperties.class);
            assertThat(properties.maxFilesPerPost()).isEqualTo(10);
            assertThat(properties.path()).isEqualTo(Path.of("data", "files"))
                    .isEqualTo(context.getBean(ValuePath.class).path);
        });
    }

    static Stream<String> paths() {
        String absolute = Path.of("build", "storage-test").toAbsolutePath().toString();
        return Stream.of("./data/other", "build/test-files", absolute, absolute.replace('\\', '/'));
    }

    /** 경로를 {@code @Value Path}로 받던 것과 같은 값이어야 한다. */
    @ParameterizedTest
    @MethodSource("paths")
    void bindsPathLikeValueInjection(String path) {
        runner.withPropertyValues("FILE_STORAGE_PATH=" + path).run(context ->
                assertThat(context.getBean(StorageProperties.class).path())
                        .isEqualTo(Path.of(path).normalize())
                        .isEqualTo(context.getBean(ValuePath.class).path));
    }

    @Test
    void storageUsesConfiguredPath() {
        runner.withUserConfiguration(PostFileStorage.class)
                .withPropertyValues("FILE_STORAGE_PATH=./build/storage-test")
                .run(context -> assertThat(context.getBean(PostFileStorage.class).resolve("key"))
                        .isEqualTo(Path.of("build", "storage-test", "key").toAbsolutePath()));
    }

    @ParameterizedTest
    @CsvSource({"path, path", "max-files-per-post, maxFilesPerPost"})
    void failsToStartWhenKeyIsMissing(String key, String field) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.remove(key);

        assertRejected(values, field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void failsToStartWithNonPositiveFileCount(String count) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.put("max-files-per-post", count);

        assertRejected(values, "maxFilesPerPost");
    }

    @ParameterizedTest
    @CsvSource({"max-files-per-post, 1", "path, build/storage-test"})
    void startsWithAllowedValue(String key, String value) {
        Map<String, String> values = new LinkedHashMap<>(VALID);
        values.put(key, value);

        boundOnly(values).run(context ->
                assertThat(context).hasNotFailed().hasSingleBean(StorageProperties.class));
    }

    /** 설정 파일을 읽지 않아 넘긴 값만 묶는다. */
    private static ApplicationContextRunner boundOnly(Map<String, String> values) {
        return new ApplicationContextRunner()
                .withUserConfiguration(Settings.class)
                .withPropertyValues(values.entrySet().stream()
                        .map(entry -> "easy-policy.storage." + entry.getKey() + "=" + entry.getValue())
                        .toArray(String[]::new));
    }

    private static void assertRejected(Map<String, String> values, String field) {
        boundOnly(values).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause()
                    .isInstanceOfSatisfying(BindValidationException.class, failure ->
                            assertThat(failure.getValidationErrors().getAllErrors())
                                    .extracting(error -> ((FieldError) error).getField())
                                    .containsExactly(field));
        });
    }

    @EnableConfigurationProperties(StorageProperties.class)
    static class Settings {
    }

    /** 비교 기준이 되는 {@code @Value} 주입. */
    static class ValuePath {
        private final Path path;

        ValuePath(@Value("${easy-policy.storage.path}") Path path) {
            this.path = path;
        }
    }
}
