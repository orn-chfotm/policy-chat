package com.easypolicy.indexing.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/** 색인 작업을 하나씩 처리하고, 할 일이 없으면 정리 대상을 지운다. */
@Component
@EnableConfigurationProperties(IndexingProperties.class)
public class IndexingWorker {

    /** 가져올 수 있는 작업을 모두 처리한 뒤 때가 된 정리 대상을 지운다. */
    public void runPending() {
        throw new UnsupportedOperationException("미구현");
    }

    /** 처리 중인 작업의 lease를 늘린다. 처리 중인 작업이 없으면 아무것도 하지 않는다. */
    public void heartbeat() {
        throw new UnsupportedOperationException("미구현");
    }
}
