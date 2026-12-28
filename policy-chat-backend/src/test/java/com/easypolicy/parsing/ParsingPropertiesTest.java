package com.easypolicy.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.parsing.extract.ParsingProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** PDF 추출 설정. 컨테이너 없이 실제 설정 파일을 읽는다. */
class ParsingPropertiesTest {

    @Test
    void bindsValuesFromApplicationYml() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(Settings.class)
                .run(context -> assertThat(context.getBean(ParsingProperties.class)).isEqualTo(
                        new ParsingProperties(300, "512m", Duration.ofMinutes(2), Duration.ofSeconds(1))));
    }

    @EnableConfigurationProperties(ParsingProperties.class)
    static class Settings {
    }
}
