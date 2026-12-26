package com.easypolicy.indexing.dto;

/** 재시도할 색인 작업이 속한 게시판과 게시글. 게시판 행을 잠그기 전에 Entity 없이 읽는다. */
public record IndexingJobTarget(Long boardId, Long postId) {
}
