package com.easypolicy.indexing.dto;

/** ES에서 지울 때가 된 글. */
public record CleanupTarget(Long boardId, Long postId) {
}
