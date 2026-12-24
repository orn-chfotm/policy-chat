package com.easypolicy.search.adapter;

import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchPort;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Elastic Java Client로 구현한 {@link SearchPort}. */
@Component
public class ElasticsearchSearchAdapter implements SearchPort {

    static final String INDEX = "regulations-v1";

    public ElasticsearchSearchAdapter(ElasticsearchClient client) {
    }

    @Override
    public void ensureIndex(String modelProfile) {
    }

    @Override
    public void index(List<ChunkDocument> documents) {
    }

    @Override
    public void refresh() {
    }

    @Override
    public Set<String> findDocumentIds(Long postId) {
        return Set.of();
    }

    @Override
    public long countEmbedded(Long postId) {
        return 0;
    }

    @Override
    public long countByContent(Long postId, String text) {
        return 0;
    }

    @Override
    public OptionalDouble findTopVectorScore(Long postId, float[] vector) {
        return OptionalDouble.empty();
    }

    @Override
    public void deletePost(Long boardId, Long postId) {
    }
}
