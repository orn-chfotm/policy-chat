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

    /** 중단된 작업을 자동으로 다시 시작하는 상한. 관리자의 재시도는 막지 않는다. */
    private static final int MAX_ATTEMPT = 3;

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

    /**
     * 끝내지 못한 채 남은 작업을 처음부터 다시 하게 한다. 이미 {@value #MAX_ATTEMPT}번 시작했으면 같은 파일을 끝없이
     * 반복하지 않게 실패로 끝낸다.
     */
    public void recover() {
        if (attempt < MAX_ATTEMPT) {
            this.state = ParseJobState.PENDING;
        } else {
            fail("처리가 반복해서 중단됐습니다. 잠시 뒤 다시 시도해주세요.");
        }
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
