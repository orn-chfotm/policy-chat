package com.easypolicy.indexing.service;

import com.easypolicy.board.service.BoardService;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.indexing.code.IndexingExceptionCode;
import com.easypolicy.indexing.domain.IndexingJob;
import com.easypolicy.indexing.domain.IndexingJobState;
import com.easypolicy.indexing.dto.ClaimableJob;
import com.easypolicy.indexing.dto.ClaimedJob;
import com.easypolicy.indexing.dto.CleanupTarget;
import com.easypolicy.indexing.repository.IndexCleanupQueryRepository;
import com.easypolicy.indexing.repository.IndexCleanupRepository;
import com.easypolicy.indexing.repository.IndexingJobQueryRepository;
import com.easypolicy.indexing.repository.IndexingJobRepository;
import com.easypolicy.post.service.PostService;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Worker가 색인 작업을 진행하며 쓰는 짧은 트랜잭션.
 *
 * <p>행 잠금 순서는 게시판, 작업, 게시글, 정리 기록이다. 게시판을 잠그지 않는 트랜잭션도 작업을 정리 기록보다 먼저
 * 잠근다.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class IndexingExecutionService {

    private static final String EXHAUSTED =
            "색인 작업이 반복해서 중단돼 발행에 실패했습니다. 다시 시도해주세요.";
    private static final List<IndexingJobState> IN_PROGRESS =
            List.of(IndexingJobState.QUEUED, IndexingJobState.RUNNING, IndexingJobState.VERIFYING);

    private final IndexingJobRepository indexingJobRepository;
    private final IndexingJobQueryRepository indexingJobQueryRepository;
    private final IndexCleanupRepository indexCleanupRepository;
    private final IndexCleanupQueryRepository indexCleanupQueryRepository;
    private final BoardService boardService;
    private final PostService postService;
    private final IndexingProperties properties;

    /**
     * 대기 중이거나 lease가 지난 작업 하나를 가져온다. 다른 트랜잭션이 잠근 작업은 건너뛴다. 실행 횟수를 다 쓴 작업은
     * 가져오지 않고 실패로 끝낸다.
     */
    @Transactional
    public Optional<ClaimedJob> claim(String owner) {
        Optional<ClaimableJob> next = indexingJobQueryRepository.lockNextClaimable();
        while (next.isPresent() && next.get().attempt() >= properties.maxAttempts()) {
            ClaimableJob exhausted = next.get();
            // claim이 행을 잠갔으므로 경쟁 없이 읽는다. 없으면 불변식 위반이라 예외로 claim을 되돌린다
            IndexingJob job = indexingJobRepository.findById(exhausted.jobId())
                    .orElseThrow(() -> new ApplicationException(IndexingExceptionCode.INDEXING_JOB_NOT_FOUND));
            job.failExhausted(EXHAUSTED);
            // 다음 lockNextClaimable(native)이 이 변경을 보도록 먼저 반영한다. 아니면 같은 작업이 다시 선택된다
            indexingJobRepository.flush();
            indexCleanupQueryRepository.schedule(exhausted.boardId(), exhausted.postId(), Duration.ZERO);
            next = indexingJobQueryRepository.lockNextClaimable();
        }
        return next.map(job -> {
            indexingJobQueryRepository.start(job.jobId(), owner, properties.lease());
            return new ClaimedJob(job.jobId(), job.boardId(), job.postId(), owner, job.fence() + 1,
                    job.modelProfile());
        });
    }

    /** lease를 늘린다. 소유권을 잃었으면 아무것도 바꾸지 않고 false. */
    @Transactional
    public boolean heartbeat(ClaimedJob job) {
        return indexingJobQueryRepository.extendLease(job, properties.lease());
    }

    /** 색인 저장까지 끝난 청크 수를 남긴다. 소유권을 잃었으면 false. */
    @Transactional
    public boolean saveProgress(ClaimedJob job, int processed) {
        return indexingJobQueryRepository.updateProcessed(job, processed);
    }

    /** 검증 단계로 바꾼다. 소유권을 잃었으면 false. */
    @Transactional
    public boolean startVerifying(ClaimedJob job) {
        return indexingJobQueryRepository.changeState(job, IndexingJobState.VERIFYING);
    }

    /** 발행 전환을 한 트랜잭션에서 끝낸다. 소유권을 잃었으면 아무것도 바꾸지 않고 false. */
    @Transactional
    public boolean complete(ClaimedJob job) {
        // 게시판을 잠그기 전에는 Entity를 읽지 않는다
        boardService.lock(job.boardId());
        if (!indexingJobQueryRepository.lockOwned(job)) {
            return false;
        }
        Long previousPostId = boardService.get(job.boardId()).activePostId();
        postService.publish(job.boardId(), job.postId(), previousPostId);
        boardService.activate(job.boardId(), job.postId());
        indexingJobQueryRepository.changeState(job, IndexingJobState.SUCCESS);
        if (previousPostId != null && !Objects.equals(previousPostId, job.postId())) {
            indexCleanupQueryRepository.schedule(job.boardId(), previousPostId, properties.cleanupDelay());
        }
        indexCleanupRepository.deleteByPostId(job.postId());
        return true;
    }

    /** 작업을 실패로 끝내고 글을 바로 지울 정리 대상으로 기록한다. 소유권을 잃었으면 false. */
    @Transactional
    public boolean fail(ClaimedJob job, String error) {
        if (!indexingJobQueryRepository.fail(job, error)) {
            return false;
        }
        indexCleanupQueryRepository.schedule(job.boardId(), job.postId(), Duration.ZERO);
        return true;
    }

    /** 지울 때가 된 정리 대상을 오래된 것부터 조회한다. */
    public List<CleanupTarget> findDueCleanups() {
        return indexCleanupQueryRepository.findDue();
    }

    /**
     * ES 문서를 지우기 직전의 확인. 활성 글이면 기록만 지우고, 진행 중인 작업이 있는 글은 기록을 남긴다.
     *
     * @return ES 문서를 지워야 하면 true
     */
    @Transactional
    public boolean prepareCleanup(CleanupTarget target) {
        if (Objects.equals(boardService.get(target.boardId()).activePostId(), target.postId())) {
            indexCleanupRepository.deleteByPostId(target.postId());
            return false;
        }
        return !indexingJobRepository.existsByPostIdAndStateIn(target.postId(), IN_PROGRESS);
    }

    /** ES 문서를 지운 글의 정리 기록을 지운다. */
    @Transactional
    public void finishCleanup(CleanupTarget target) {
        indexCleanupRepository.deleteByPostId(target.postId());
    }

    /** 실패한 정리를 나중에 다시 하도록 미룬다. */
    @Transactional
    public void postponeCleanup(CleanupTarget target) {
        indexCleanupQueryRepository.schedule(target.boardId(), target.postId(), properties.cleanupRetryDelay());
    }
}
