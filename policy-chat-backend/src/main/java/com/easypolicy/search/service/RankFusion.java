package com.easypolicy.search.service;

import com.easypolicy.search.port.HybridHits;
import java.util.List;

/** BM25와 kNN 결과를 순위만으로 결합한다(RRF). */
public final class RankFusion {

    private RankFusion() {
    }

    /**
     * {@code 1/(60+순위)}를 합산해 높은 순으로 {@code limit}개를 고른다. 같은 점수는 {@code postId}, {@code chunkId}가
     * 작은 순이다.
     */
    public static List<RankedChunk> fuse(HybridHits hits, int limit) {
        return List.of();
    }
}
