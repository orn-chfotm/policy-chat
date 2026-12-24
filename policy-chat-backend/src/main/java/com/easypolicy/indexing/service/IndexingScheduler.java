package com.easypolicy.indexing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 색인 Worker를 주기적으로 부른다. {@code easy-policy.indexing.enabled=false}로 끈다. */
@Component
@ConditionalOnProperty(name = "easy-policy.indexing.enabled", matchIfMissing = true)
@RequiredArgsConstructor
public class IndexingScheduler {

    private final IndexingWorker indexingWorker;

    @Scheduled(fixedDelayString = "${easy-policy.indexing.poll-delay}")
    void runPending() {
        indexingWorker.runPending();
    }

    /** 색인과 다른 스케줄러 스레드에서 돈다. 외부 호출이 lease보다 길 수 있다. */
    @Scheduled(fixedDelayString = "${easy-policy.indexing.heartbeat}")
    void heartbeat() {
        indexingWorker.heartbeat();
    }
}
