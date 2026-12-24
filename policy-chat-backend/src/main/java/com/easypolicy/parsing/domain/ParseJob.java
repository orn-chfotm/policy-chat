package com.easypolicy.parsing.domain;

import com.easypolicy.global.domain.BaseTimeEntity;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.parsing.code.ParsingExceptionCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "parse_jobs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ParseJob extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "job_id")
    private Long id;

    @Column(nullable = false)
    private Long postId;

    @Column(nullable = false)
    private Long fileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ParseJobState state;

    @Column(nullable = false)
    private int attempt;

    @Column(length = 500)
    private String error;

    private ParseJob(Long postId, Long fileId) {
        this.postId = postId;
        this.fileId = fileId;
        this.state = ParseJobState.PENDING;
    }

    public static ParseJob create(Long postId, Long fileId) {
        return new ParseJob(postId, fileId);
    }

    public void start() {
        this.state = ParseJobState.RUNNING;
        this.attempt++;
    }

    /** 서버가 멈춰 끝내지 못한 작업을 처음부터 다시 하게 한다. */
    public void requeue() {
        this.state = ParseJobState.PENDING;
    }

    /** 실패한 작업을 다시 대기시킨다. */
    public void retry() {
        if (state != ParseJobState.FAILED) {
            throw new ApplicationException(ParsingExceptionCode.PARSING_JOB_NOT_FAILED);
        }
        this.state = ParseJobState.PENDING;
        this.error = null;
    }

    public boolean isInProgress() {
        return state == ParseJobState.PENDING || state == ParseJobState.RUNNING;
    }

    public void succeed() {
        this.state = ParseJobState.SUCCEEDED;
    }

    /** 화면에 그대로 보여줄 문장을 남긴다. 규정 본문을 넣지 않는다. */
    public void fail(String error) {
        this.state = ParseJobState.FAILED;
        this.error = error;
    }

    public Long getId() {
        return id;
    }

    public Long getPostId() {
        return postId;
    }

    public Long getFileId() {
        return fileId;
    }

    public ParseJobState getState() {
        return state;
    }

    public int getAttempt() {
        return attempt;
    }

    public String getError() {
        return error;
    }
}
