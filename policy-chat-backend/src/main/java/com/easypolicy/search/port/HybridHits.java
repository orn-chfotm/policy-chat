package com.easypolicy.search.port;

import java.util.List;

/** BM25({@code lexical})와 kNN({@code dense}) 결과. 각 목록은 순위 순이다. */
public record HybridHits(List<SearchHit> lexical, List<SearchHit> dense) {
    public HybridHits {
        lexical = List.copyOf(lexical);
        dense = List.copyOf(dense);
    }
}
