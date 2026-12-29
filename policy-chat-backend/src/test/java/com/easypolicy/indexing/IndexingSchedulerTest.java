package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.easypolicy.global.config.SchedulingConfig;
import com.easypolicy.indexing.service.IndexingProperties;
import com.easypolicy.indexing.service.IndexingScheduler;
import com.easypolicy.indexing.service.IndexingWorker;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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

/** 스케줄 연결. 컨테이너 없이 실제 설정 파일의 스케줄러 스레드 수를 쓴다. */
class IndexingSchedulerTest {

    private final IndexingWorker worker = mock(IndexingWorker.class);

    /** 설정 파일을 읽지 않는다. */
    private final ApplicationContextRunner bare = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
            .withUserConfiguration(SchedulingConfig.class, IndexingScheduler.class)
            .withBean(IndexingWorker.class, () -> worker);

    private final ApplicationContextRunner base = bare.withInitializer(new ConfigDataApplicationContextInitializer());

    private final ApplicationContextRunner configured = base.withUserConfiguration(Settings.class);

    private final ApplicationContextRunner runner = configured
            .withPropertyValues("easy-policy.indexing.poll-delay=20ms", "easy-policy.indexing.heartbeat=20ms");

    @Test
    void callsWorkerAndKeepsHeartbeatWhileIndexing() {
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> release.await(30, TimeUnit.SECONDS)).when(worker).runPending();

        runner.withPropertyValues("easy-policy.indexing.enabled=true").run(context -> {
            try {
                await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                    verify(worker).runPending();
                    verify(worker, atLeast(3)).heartbeat();
                });
            } finally {
                release.countDown();
            }
        });
    }

    @Test
    void registersPollAndHeartbeatWithConfiguredIntervals() {
        configured.withPropertyValues("easy-policy.indexing.enabled=true").run(context -> {
            List<FixedDelayTask> tasks = tasks(context);
            assertThat(tasks)
                    .extracting(FixedDelayTask::getIntervalDuration, FixedDelayTask::getInitialDelayDuration)
                    .containsExactlyInAnyOrder(tuple(Duration.ofSeconds(1), Duration.ZERO),
                            tuple(Duration.ofSeconds(30), Duration.ZERO));
            // 첫 실행이 끝난 뒤에 확인해야 자동 실행과 섞이지 않는다
            await().untilAsserted(() -> {
                verify(worker).runPending();
                verify(worker).heartbeat();
            });

            clearInvocations(worker);
            task(tasks, Duration.ofSeconds(30)).getRunnable().run();
            verify(worker).heartbeat();

            clearInvocations(worker);
            task(tasks, Duration.ofSeconds(1)).getRunnable().run();
            verify(worker, atLeastOnce()).runPending();
            verify(worker, never()).heartbeat();
        });
    }

    @Test
    void runsByDefaultWhenEnabledIsMissing() {
        bare.withUserConfiguration(Settings.class)
                .withPropertyValues("easy-policy.indexing.poll-delay=1s", "easy-policy.indexing.heartbeat=30s",
                        "easy-policy.indexing.lease=2m", "easy-policy.indexing.external-retries=3",
                        "easy-policy.indexing.retry-delay=1s", "easy-policy.indexing.max-attempts=4",
                        "easy-policy.indexing.embedding-batch-size=4", "easy-policy.indexing.cleanup-delay=5m",
                        "easy-policy.indexing.cleanup-retry-delay=5m")
                .run(context -> {
                    assertThat(context.getEnvironment().containsProperty("easy-policy.indexing.enabled")).isFalse();
                    assertThat(tasks(context)).extracting(FixedDelayTask::getIntervalDuration)
                            .containsExactlyInAnyOrder(Duration.ofSeconds(1), Duration.ofSeconds(30));
                });
    }

    @Test
    void canBeDisabled() {
        runner.withPropertyValues("easy-policy.indexing.enabled=false").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(tasks(context)).isEmpty();
            verifyNoInteractions(worker);
        });
    }

    /** 간격은 설정 키가 아니라 설정 Bean에서 받는다. */
    @Test
    void followsPropertiesBeanIntervals() {
        // 테스트 설정이 색인을 끄므로 지금의 켜짐 조건도 참이 되게 한다
        withProperties(properties(true)).withPropertyValues("easy-policy.indexing.enabled=true").run(context ->
                assertThat(tasks(context)).extracting(FixedDelayTask::getIntervalDuration)
                        .containsExactlyInAnyOrder(Duration.ofSeconds(7), Duration.ofSeconds(9)));
    }

    /** 실행 여부는 설정 키가 아니라 설정 Bean에서 받는다. */
    @Test
    void followsPropertiesBeanWhenDisabled() {
        withProperties(properties(false)).withPropertyValues("easy-policy.indexing.enabled=true").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(tasks(context)).isEmpty();
        });
    }

    private ApplicationContextRunner withProperties(IndexingProperties properties) {
        return base.withBean(IndexingProperties.class, () -> properties, definition -> definition.setPrimary(true));
    }

    private static IndexingProperties properties(boolean enabled) {
        return new IndexingProperties(enabled, Duration.ofSeconds(7), Duration.ofMinutes(2), Duration.ofSeconds(9), 3,
                Duration.ofSeconds(1), 4, 4, Duration.ofMinutes(5), Duration.ofMinutes(5));
    }

    private static List<FixedDelayTask> tasks(ApplicationContext context) {
        return context.getBeansOfType(ScheduledTaskHolder.class).values().stream()
                .flatMap(holder -> holder.getScheduledTasks().stream())
                .map(ScheduledTask::getTask)
                .map(FixedDelayTask.class::cast)
                .toList();
    }

    private static FixedDelayTask task(List<FixedDelayTask> tasks, Duration interval) {
        return tasks.stream().filter(task -> task.getIntervalDuration().equals(interval)).findFirst().orElseThrow();
    }

    @EnableConfigurationProperties(IndexingProperties.class)
    static class Settings {
    }
}
