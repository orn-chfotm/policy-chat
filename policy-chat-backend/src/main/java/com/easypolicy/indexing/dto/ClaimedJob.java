package com.easypolicy.indexing.dto;

/**
 * Worker가 가져온 색인 작업. 이후의 모든 보고는 {@code owner}와 {@code fence}가 그대로일 때만 반영된다.
 */
public record ClaimedJob(Long jobId, Long boardId, Long postId, String owner, long fence, String modelProfile) {
}
