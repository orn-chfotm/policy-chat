package com.easypolicy.search.service;

import com.easypolicy.search.port.ChunkDocument;

/** RRF로 결합한 청크 하나. kNN 결과에 없던 청크의 {@code vectorScore}는 null이다. */
public record RankedChunk(ChunkDocument chunk, Double vectorScore) {
}
