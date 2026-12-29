package com.easypolicy.indexing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

/** 색인 Worker를 주기적으로 부른다. {@link IndexingProperties#enabled()}가 거짓이면 스케줄을 등록하지 않는다. */
@Component
@RequiredArgsConstructor
public class IndexingScheduler implements SchedulingConfigurer {

    private final IndexingWorker indexingWorker;
    private final IndexingProperties properties;

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        if (!properties.enabled()) {
            return;
        }
        registrar.addFixedDelayTask(this::runPending, properties.pollDelay());
        registrar.addFixedDelayTask(this::heartbeat, properties.heartbeat());
    }

    void runPending() {
        indexingWorker.runPending();
    }

    /** 색인과 다른 스케줄러 스레드에서 돈다. 외부 호출이 lease보다 길 수 있다. */
    void heartbeat() {
        indexingWorker.heartbeat();
    }
}
