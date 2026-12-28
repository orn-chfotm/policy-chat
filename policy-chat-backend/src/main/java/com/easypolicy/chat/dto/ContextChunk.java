package com.easypolicy.chat.dto;

import com.easypolicy.search.port.ChunkDocument;

/**
 * 모델에 줄 근거 청크 하나. {@code core}면 검색으로 고른 핵심 청크이고 아니면 관계로 찾은 관련 청크다. 관련 청크와
 * kNN 결과에 없던 청크의 {@code vectorScore}는 null이다.
 */
public record ContextChunk(boolean core, ChunkDocument chunk, Double vectorScore) {
}
