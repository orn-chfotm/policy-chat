package com.easypolicy.indexing.service;

import com.easypolicy.indexing.dto.ClaimedJob;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Worker가 색인 작업을 진행하며 쓰는 짧은 트랜잭션. */
@Service
public class IndexingExecutionService {

    /**
     * 대기 중이거나 lease가 지난 작업 하나를 가져온다. 다른 트랜잭션이 잠근 작업은 건너뛴다. 실행 횟수를 다 쓴 작업은
     * 가져오지 않고 실패로 끝낸다.
     */
    @Transactional
    public Optional<ClaimedJob> claim(String owner) {
        throw new UnsupportedOperationException("미구현");
    }

    /** lease를 늘린다. 소유권을 잃었으면 아무것도 바꾸지 않고 false. */
    @Transactional
    public boolean heartbeat(ClaimedJob job) {
        throw new UnsupportedOperationException("미구현");
    }

    /** 색인 저장까지 끝난 청크 수를 남긴다. 소유권을 잃었으면 false. */
    @Transactional
    public boolean saveProgress(ClaimedJob job, int processed) {
        throw new UnsupportedOperationException("미구현");
    }

    /** 검증 단계로 바꾼다. 소유권을 잃었으면 false. */
    @Transactional
    public boolean startVerifying(ClaimedJob job) {
        throw new UnsupportedOperationException("미구현");
    }

    /** 발행 전환을 한 트랜잭션에서 끝낸다. 소유권을 잃었으면 아무것도 바꾸지 않고 false. */
    @Transactional
    public boolean complete(ClaimedJob job) {
        throw new UnsupportedOperationException("미구현");
    }

    /** 작업을 실패로 끝내고 글을 바로 지울 정리 대상으로 기록한다. 소유권을 잃었으면 false. */
    @Transactional
    public boolean fail(ClaimedJob job, String error) {
        throw new UnsupportedOperationException("미구현");
    }
}
