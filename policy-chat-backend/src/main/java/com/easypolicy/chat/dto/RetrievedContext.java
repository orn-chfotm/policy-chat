package com.easypolicy.chat.dto;

import java.util.List;

/** 질문 하나의 검색 결과. {@code topVectorScore}는 kNN 1위의 점수이고 kNN 결과가 없으면 null이다. */
public record RetrievedContext(List<ContextChunk> chunks, Double topVectorScore) {
    public RetrievedContext {
        chunks = List.copyOf(chunks);
    }
}
