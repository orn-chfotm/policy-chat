package com.easypolicy.chat.dto;

import java.util.List;

/**
 * 질문 하나의 검색 결과. {@code topVectorScore}는 kNN 1위의 점수이고 kNN 결과가 없으면 null이다.
 * {@code clauseMatched}는 질문의 조항 번호와 조항 번호가 같은 핵심 청크가 {@code chunks}에 있는지다.
 * {@code essentialDropped}는 예산 때문에 핵심 청크나 예외 청크가 {@code chunks}에서 빠졌는지다.
 */
public record RetrievedContext(List<ContextChunk> chunks, Double topVectorScore, boolean clauseMatched,
        boolean essentialDropped) {
    public RetrievedContext {
        chunks = List.copyOf(chunks);
    }
}
