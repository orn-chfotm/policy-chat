package com.easypolicy.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.easypolicy.global.config.SchedulingConfig;
import com.easypolicy.parsing.extract.ParsingProperties;
import com.easypolicy.parsing.extract.PdfExtractProcess;
import com.easypolicy.parsing.service.ParseJobService;
import com.easypolicy.parsing.service.ParseWorker;
import com.easypolicy.post.service.PostFileStorage;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/** 추출 작업의 스케줄 연결. 컨테이너 없이 실제 설정 파일을 읽는다. */
class ParseScheduleTest {

    private final ParseJobService parseJobService = mock(ParseJobService.class);

    private final ApplicationContextRunner base = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
            .withUserConfiguration(SchedulingConfig.class, ParseWorker.class)
            .withBean(ParseJobService.class, () -> parseJobService)
            .withBean(PostFileStorage.class, () -> mock(PostFileStorage.class))
            .withBean(PdfExtractProcess.class, () -> mock(PdfExtractProcess.class));

    private final ApplicationContextRunner runner = base.withUserConfiguration(Settings.class);

    @Test
    void registersPollTaskWithConfiguredInterval() {
        runner.run(context -> {
            List<FixedDelayTask> tasks = tasks(context);
            assertThat(tasks)
                    .extracting(FixedDelayTask::getIntervalDuration, FixedDelayTask::getInitialDelayDuration)
                    .containsExactly(tuple(Duration.ofSeconds(1), Duration.ZERO));

            clearInvocations(parseJobService);
            tasks.getFirst().getRunnable().run();
            verify(parseJobService, atLeastOnce()).recoverInterrupted();
        });
    }

    @Test
    void followsOverriddenPollDelayKey() {
        runner.withPropertyValues("easy-policy.parsing.poll-delay=100ms").run(context ->
                assertThat(tasks(context)).extracting(FixedDelayTask::getIntervalDuration)
                        .containsExactly(Duration.ofMillis(100)));
    }

    /** 간격은 설정 키가 아니라 설정 Bean에서 받는다. */
    @Test
    void followsPropertiesBeanInterval() {
        ParsingProperties properties =
                new ParsingProperties(300, "512m", Duration.ofMinutes(2), Duration.ofSeconds(7));

        base.withBean(ParsingProperties.class, () -> properties, definition -> definition.setPrimary(true))
                .run(context -> assertThat(tasks(context)).extracting(FixedDelayTask::getIntervalDuration)
                        .containsExactly(Duration.ofSeconds(7)));
    }

    private static List<FixedDelayTask> tasks(ApplicationContext context) {
        return context.getBeansOfType(ScheduledTaskHolder.class).values().stream()
                .flatMap(holder -> holder.getScheduledTasks().stream())
                .map(ScheduledTask::getTask)
                .map(FixedDelayTask.class::cast)
                .toList();
    }

    @EnableConfigurationProperties(ParsingProperties.class)
    static class Settings {
    }
}
