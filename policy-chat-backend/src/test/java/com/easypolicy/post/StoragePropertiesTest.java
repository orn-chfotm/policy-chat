package com.easypolicy.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.easypolicy.post.service.PostFileStorage;
import com.easypolicy.post.service.StorageProperties;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 원본 파일 저장 설정. 컨테이너 없이 실제 설정 파일을 읽는다. */
class StoragePropertiesTest {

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
