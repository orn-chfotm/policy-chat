package com.easypolicy.indexing.dto;

import com.easypolicy.indexing.domain.IndexingJobState;

/** 발행 요청·Job 조회·재시도 API가 돌려주는 색인 작업. */
public record IndexingJobResponse(
        Long jobId,
        Long postId,
        IndexingJobState state,
        int attempt,
        int total,
        int processed,
        String error
) {
}
