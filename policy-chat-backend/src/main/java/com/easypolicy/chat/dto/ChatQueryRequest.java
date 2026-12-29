package com.easypolicy.chat.dto;

/** {@code POST /api/chat/query}의 요청. */
public record ChatQueryRequest(String question, Selected selected) {

    /** 되묻기에서 고른 청크. */
    public record Selected(Long postId, Long chunkId) {
    }
}
