package com.easypolicy.search;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.search.port.HybridHits;
import com.easypolicy.search.port.SearchHit;
import com.easypolicy.search.service.RankFusion;
import com.easypolicy.search.service.RankedChunk;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

/** 기대 순서는 {@code 1/(60+순위)}를 손으로 계산한 값이다. */
class RankFusionTest {

    @Test
    void 두_검색의_순위_점수를_합산하고_중복을_하나로_만든다() {
        // 30: 1/63+1/61=0.032266, 20: 1/62+1/62=0.032258, 10: 1/61=0.016393, 40: 1/63=0.015873
        var hits = new HybridHits(List.of(hit(1, 10, 9.0), hit(1, 20, 8.0), hit(1, 30, 7.0)),
                List.of(hit(1, 30, 0.9), hit(1, 20, 0.8), hit(1, 40, 0.7)));

        List<RankedChunk> result = RankFusion.fuse(hits, 5);

        assertThat(result).extracting(ranked -> ranked.chunk().chunkId()).containsExactly(30L, 20L, 10L, 40L);
        assertThat(result).extracting(RankedChunk::vectorScore).containsExactly(0.9, 0.8, null, 0.7);
    }

    @Test
    void BM25_결과만_있으면_그_순서이고_벡터_점수가_없다() {
        List<RankedChunk> result = RankFusion.fuse(
                new HybridHits(List.of(hit(1, 3, 9.0), hit(1, 1, 8.0)), List.of()), 5);

        assertThat(result).extracting(ranked -> ranked.chunk().chunkId()).containsExactly(3L, 1L);
        assertThat(result).extracting(RankedChunk::vectorScore).containsOnlyNulls();
    }

    @Test
    void kNN_결과만_있으면_그_순서이고_벡터_점수가_원값이다() {
        List<RankedChunk> result = RankFusion.fuse(
                new HybridHits(List.of(), List.of(hit(1, 3, 0.9), hit(1, 1, 0.8))), 5);

        assertThat(result).extracting(ranked -> ranked.chunk().chunkId()).containsExactly(3L, 1L);
        assertThat(result).extracting(RankedChunk::vectorScore).containsExactly(0.9, 0.8);
    }

    @Test
    void 점수가_같으면_postId가_작은_순이다() {
        List<RankedChunk> result = RankFusion.fuse(
                new HybridHits(List.of(hit(2, 5, 9.0)), List.of(hit(1, 50, 0.9))), 5);

        assertThat(result).extracting(ranked -> ranked.chunk().documentId()).containsExactly("1:50", "2:5");
    }

    @Test
    void postId도_같으면_chunkId를_숫자로_비교한다() {
        List<RankedChunk> result = RankFusion.fuse(
                new HybridHits(List.of(hit(1, 10, 9.0)), List.of(hit(1, 9, 0.9))), 5);

        assertThat(result).extracting(ranked -> ranked.chunk().chunkId()).containsExactly(9L, 10L);
    }

    @Test
    void 상위_5개까지만_고른다() {
        List<SearchHit> lexical = LongStream.rangeClosed(1, 8).mapToObj(id -> hit(1, id, 10 - id)).toList();

        List<RankedChunk> result = RankFusion.fuse(new HybridHits(lexical, List.of()), 5);

        assertThat(result).extracting(ranked -> ranked.chunk().chunkId()).containsExactly(1L, 2L, 3L, 4L, 5L);
    }

    private static SearchHit hit(long postId, long chunkId, double score) {
        return new SearchHit(chunk(postId, chunkId).build(), score);
    }
}
