package com.easypolicy.search.service;

import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.HybridHits;
import com.easypolicy.search.port.SearchHit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** BM25와 kNN 결과를 순위만으로 결합한다(RRF). */
public final class RankFusion {

    private static final int RANK_CONSTANT = 60;

    private RankFusion() {
    }

    /**
     * {@code 1/(60+순위)}를 합산해 높은 순으로 {@code limit}개를 고른다. 같은 점수는 {@code postId}, {@code chunkId}가
     * 작은 순이다.
     */
    public static List<RankedChunk> fuse(HybridHits hits, int limit) {
        Map<String, ChunkDocument> chunks = new LinkedHashMap<>();
        Map<String, Double> scores = new HashMap<>();
        for (List<SearchHit> ranked : List.of(hits.lexical(), hits.dense())) {
            for (int i = 0; i < ranked.size(); i++) {
                ChunkDocument chunk = ranked.get(i).chunk();
                chunks.putIfAbsent(chunk.documentId(), chunk);
                scores.merge(chunk.documentId(), 1.0 / (RANK_CONSTANT + i + 1), Double::sum);
            }
        }
        Map<String, Double> vectorScores = new HashMap<>();
        hits.dense().forEach(hit -> vectorScores.put(hit.chunk().documentId(), hit.score()));
        return chunks.values().stream()
                .sorted(Comparator.comparing((ChunkDocument chunk) -> scores.get(chunk.documentId())).reversed()
                        .thenComparing(ChunkDocument::postId)
                        .thenComparing(ChunkDocument::chunkId))
                .limit(limit)
                .map(chunk -> new RankedChunk(chunk, vectorScores.get(chunk.documentId())))
                .toList();
    }
}
