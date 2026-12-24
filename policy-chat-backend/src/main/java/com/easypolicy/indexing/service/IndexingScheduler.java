package com.easypolicy.indexing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 색인 Worker를 주기적으로 부른다. {@code easy-policy.indexing.enabled=false}로 끈다. */
@Component
@ConditionalOnProperty(name = "easy-policy.indexing.enabled", matchIfMissing = true)
@RequiredArgsConstructor
public class IndexingScheduler {

    private final IndexingWorker indexingWorker;

    // 골격: 스케줄 연결은 구현 단계에서 더한다
}
