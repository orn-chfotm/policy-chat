package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.domain.IndexingJobState;
import com.easypolicy.indexing.dto.ClaimableJob;
import com.easypolicy.indexing.dto.ClaimedJob;
import java.time.Duration;
import java.util.Optional;

/**
 * Worker가 색인 작업을 가져가고 보고할 때 쓰는 쿼리. lease를 계산·비교하는 메서드({@code lockNextClaimable},
 * {@code start}, {@code extendLease})만 DB의 {@code now()}를 쓰는 native query이고, 나머지는 QueryDSL이다. 아래의
 * "소유한 작업"은 진행 중({@code RUNNING}·{@code VERIFYING})이고 owner와 fence가 같은 작업이다. 상태·처리 수·실패를
 * 바꾸는 벌크 update는 영속성 컨텍스트를 flush한 뒤 실행하고 비운다.
 */
public interface IndexingJobQueryRepository {

    /**
     * 대기 중이거나 lease가 지난 작업 중 id가 가장 작은 것의 행을 잠근다. 다른 트랜잭션이 잠근 작업은 건너뛴다.
     */
    Optional<ClaimableJob> lockNextClaimable();

    /** 잠근 작업을 {@code RUNNING}으로 바꾼다. 실행 횟수와 fence를 1 늘리고 처리 수와 오류를 지운다. */
    void start(Long jobId, String owner, Duration lease);

    /** 소유한 작업이면 행을 잠그고 true. */
    boolean lockOwned(ClaimedJob job);

    /** 소유한 작업의 lease를 늘린다. 소유한 작업이 아니면 false. */
    boolean extendLease(ClaimedJob job, Duration lease);

    /** 소유한 작업의 처리 수를 바꾼다. 소유한 작업이 아니면 false. */
    boolean updateProcessed(ClaimedJob job, int processed);

    /** 소유한 작업의 상태를 바꾼다. 소유한 작업이 아니면 false. */
    boolean changeState(ClaimedJob job, IndexingJobState state);

    /** 소유한 작업을 {@code FAILED}로 끝낸다. 소유한 작업이 아니면 false. */
    boolean fail(ClaimedJob job, String error);

    /** 잠근 작업을 소유자 확인 없이 {@code FAILED}로 끝낸다. 실행 횟수를 다 쓴 작업에만 쓴다. */
    void failExhausted(Long jobId, String error);
}
