package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.easypolicy.global.config.SchedulingConfig;
import com.easypolicy.indexing.service.IndexingScheduler;
import com.easypolicy.indexing.service.IndexingWorker;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 스케줄 연결. 컨테이너 없이 실제 설정 파일의 스케줄러 스레드 수를 쓴다. */
class IndexingSchedulerTest {

    private final IndexingWorker worker = mock(IndexingWorker.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
            .withUserConfiguration(SchedulingConfig.class, IndexingScheduler.class)
            .withBean(IndexingWorker.class, () -> worker)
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
    void canBeDisabled() {
        runner.withPropertyValues("easy-policy.indexing.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(IndexingScheduler.class));
    }
}
