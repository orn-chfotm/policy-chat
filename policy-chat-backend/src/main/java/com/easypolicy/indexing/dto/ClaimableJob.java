package com.easypolicy.indexing.dto;

/** 가져갈 수 있어 행을 잠근 색인 작업. {@code attempt}와 {@code fence}는 가져가기 전의 값이다. */
public record ClaimableJob(Long jobId, Long boardId, Long postId, int attempt, long fence, String modelProfile) {
}
