package com.easypolicy.parsing.dto;

import com.easypolicy.parsing.domain.ParseJob;
import com.easypolicy.parsing.domain.ParseJobState;
import io.swagger.v3.oas.annotations.media.Schema;

/** 파일 하나의 텍스트 추출 작업. */
public record ParseJobResponse(
        @Schema(description = "작업 id", example = "11") Long jobId,
        @Schema(description = "파일 id", example = "7") Long fileId,
        @Schema(description = "작업 상태", example = "PENDING") ParseJobState state,
        @Schema(description = "시도 횟수", example = "1") int attempt,
        @Schema(description = "실패 이유. 실패하지 않았으면 null") String error
) {
    public static ParseJobResponse from(ParseJob job) {
        return new ParseJobResponse(job.getId(), job.getFileId(), job.getState(), job.getAttempt(), job.getError());
    }
}
