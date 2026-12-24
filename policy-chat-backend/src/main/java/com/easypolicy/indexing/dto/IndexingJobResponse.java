package com.easypolicy.indexing.dto;

import com.easypolicy.indexing.domain.IndexingJob;
import com.easypolicy.indexing.domain.IndexingJobState;
import io.swagger.v3.oas.annotations.media.Schema;

/** 발행 요청·Job 조회·재시도 API가 돌려주는 색인 작업. */
public record IndexingJobResponse(
        @Schema(description = "작업 id", example = "11") Long jobId,
        @Schema(description = "게시글 id", example = "3") Long postId,
        @Schema(description = "작업 상태", example = "QUEUED") IndexingJobState state,
        @Schema(description = "Worker가 작업을 가져간 횟수", example = "1") int attempt,
        @Schema(description = "본문이 있는 청크 수", example = "42") int total,
        @Schema(description = "색인 저장까지 끝난 청크 수", example = "8") int processed,
        @Schema(description = "실패 이유. 실패하지 않았으면 null") String error
) {
    public static IndexingJobResponse from(IndexingJob job) {
        return new IndexingJobResponse(job.getId(), job.getPostId(), job.getState(), job.getAttempt(),
                job.getTotal(), job.getProcessed(), job.getError());
    }
}
