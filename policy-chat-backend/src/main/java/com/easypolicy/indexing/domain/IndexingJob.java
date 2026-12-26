package com.easypolicy.indexing.domain;

import com.easypolicy.global.domain.BaseTimeEntity;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.indexing.code.IndexingExceptionCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "indexing_jobs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IndexingJob extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "job_id")
    private Long id;

    @Column(nullable = false)
    private Long boardId;

    @Column(nullable = false)
    private Long postId;

    @Column(nullable = false, length = 100)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IndexingJobState state;

    @Column(nullable = false)
    private int attempt;

    @Column(length = 100)
    private String owner;

    private Instant leaseUntil;

    @Column(nullable = false)
    private long fence;

    @Column(nullable = false, length = 200)
    private String modelProfile;

    @Column(nullable = false)
    private int total;

    @Column(nullable = false)
    private int processed;

    @Column(length = 500)
    private String error;

    private IndexingJob(Long boardId, Long postId, String idempotencyKey, String modelProfile, int total) {
        this.boardId = boardId;
        this.postId = postId;
        this.idempotencyKey = idempotencyKey;
        this.modelProfile = modelProfile;
        this.total = total;
        this.state = IndexingJobState.QUEUED;
    }

    public static IndexingJob queued(Long boardId, Long postId, String idempotencyKey, String modelProfile,
            int total) {
        return new IndexingJob(boardId, postId, idempotencyKey, modelProfile, total);
    }

    public void requireFailed() {
        if (state != IndexingJobState.FAILED) {
            throw new ApplicationException(IndexingExceptionCode.INDEXING_JOB_NOT_FAILED);
        }
    }

    /**
     * 실패한 작업을 처음부터 다시 대기시킨다. 시도 횟수에 제한이 있어 0으로 되돌린다. fence는 줄이지 않고 모델 profile은
     * 바꾸지 않는다.
     */
    public void retry() {
        requireFailed();
        this.state = IndexingJobState.QUEUED;
        this.attempt = 0;
        this.processed = 0;
        this.error = null;
        this.owner = null;
        this.leaseUntil = null;
    }

    /**
     * 실행 횟수를 다 쓴 작업을 실패로 끝내고 원인을 기록한다. 대기·실행·검증 중인 작업만 끝낼 수 있다.
     *
     * @throws ApplicationException {@code INDEXING_JOB_NOT_IN_PROGRESS}: 이미 끝난 작업일 때
     */
    public void failExhausted(String error) {
        if (state != IndexingJobState.QUEUED && state != IndexingJobState.RUNNING
                && state != IndexingJobState.VERIFYING) {
            throw new ApplicationException(IndexingExceptionCode.INDEXING_JOB_NOT_IN_PROGRESS);
        }
        this.state = IndexingJobState.FAILED;
        this.error = error;
    }

    public Long getId() {
        return id;
    }

    public Long getPostId() {
        return postId;
    }

    public IndexingJobState getState() {
        return state;
    }

    public int getAttempt() {
        return attempt;
    }

    public int getTotal() {
        return total;
    }

    public int getProcessed() {
        return processed;
    }

    public String getError() {
        return error;
    }
}
