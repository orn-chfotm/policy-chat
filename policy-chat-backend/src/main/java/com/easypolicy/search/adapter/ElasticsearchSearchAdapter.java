package com.easypolicy.search.adapter;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Conflicts;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.json.JsonData;
import co.elastic.clients.transport.TransportException;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.HybridHits;
import com.easypolicy.search.port.SearchScope;
import com.easypolicy.search.port.SearchException;
import com.easypolicy.search.port.SearchException.Reason;
import com.easypolicy.search.port.SearchPort;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Elastic Java Client로 구현한 {@link SearchPort}. */
@Component
@RequiredArgsConstructor
public class ElasticsearchSearchAdapter implements SearchPort {

    static final String INDEX = "regulations-v1";

    // 벡터를 담은 요청이 ES의 요청 크기 제한을 넘지 않게 나눠 보낸다
    private static final int BULK_SIZE = 500;
    private static final int PAGE_SIZE = 1000;
    private static final int REPORTED_ITEMS = 5;

    private static final String MAPPINGS = """
            {
              "dynamic": "strict",
              "properties": {
                "boardId": { "type": "keyword" },
                "postId": { "type": "keyword" },
                "chunkId": { "type": "keyword" },
                "parentId": { "type": "keyword" },
                "type": { "type": "keyword" },
                "categoryPath": { "type": "keyword" },
                "title": { "type": "text", "analyzer": "nori" },
                "content": { "type": "text", "analyzer": "nori" },
                "breadcrumbText": { "type": "text", "analyzer": "nori" },
                "clauseNo": { "type": "keyword" },
                "fileId": { "type": "keyword" },
                "sourceAnchor": { "type": "object", "enabled": false },
                "relations": { "type": "object", "enabled": false },
                "effectiveFrom": { "type": "date", "format": "strict_date" },
                "effectiveTo": { "type": "date", "format": "strict_date" },
                "embedding": {
                  "type": "dense_vector", "dims": 1024, "index": true, "similarity": "cosine",
                  "index_options": { "type": "hnsw", "m": 16, "ef_construction": 100 }
                }
              }
            }
            """;

    private final ElasticsearchClient client;

    @Override
    public void ensureIndex(String modelProfile) {
        if (!indexExists() && createIndex(modelProfile)) {
            return;
        }
        String stored = call("인덱스 mapping 조회", () -> {
            JsonData value = client.indices().getMapping(g -> g.index(INDEX))
                    .get(INDEX).mappings().meta().get("modelProfile");
            return value == null ? null : value.to(String.class);
        });
        if (!modelProfile.equals(stored)) {
            throw new SearchException(Reason.PROFILE_MISMATCH, "인덱스의 모델 profile이 다르다: " + INDEX);
        }
    }

    @Override
    public void index(List<ChunkDocument> documents) {
        if (documents.isEmpty()) {
            return;
        }
        // bulk는 없는 인덱스를 계약과 다른 mapping으로 자동 생성하므로 먼저 확인한다
        if (!indexExists()) {
            throw new SearchException(Reason.REJECTED, "색인할 인덱스가 없다: " + INDEX);
        }
        for (int from = 0; from < documents.size(); from += BULK_SIZE) {
            bulk(documents.subList(from, Math.min(from + BULK_SIZE, documents.size())));
        }
    }

    @Override
    public void refresh() {
        call("refresh", () -> {
            checkShards("refresh", client.indices().refresh(r -> r.index(INDEX)).shards().failed());
            return null;
        });
    }

    @Override
    public Set<String> findDocumentIds(Long postId) {
        return call("문서 id 조회", () -> {
            Set<String> ids = new HashSet<>();
            List<FieldValue> after = List.of();
            List<Hit<Void>> hits;
            do {
                List<FieldValue> searchAfter = after;
                var response = client.search(s -> {
                    s.index(INDEX)
                            .query(postQuery(postId))
                            .size(PAGE_SIZE)
                            // chunkId는 한 글 안에서 고유해 다음 페이지의 기준이 된다
                            .sort(o -> o.field(f -> f.field("chunkId").order(SortOrder.Asc)))
                            .source(c -> c.fetch(false))
                            .allowPartialSearchResults(false);
                    if (!searchAfter.isEmpty()) {
                        s.searchAfter(searchAfter);
                    }
                    return s;
                }, Void.class);
                hits = response.hits().hits();
                for (Hit<Void> hit : hits) {
                    ids.add(hit.id());
                    after = hit.sort();
                }
            } while (hits.size() == PAGE_SIZE);
            return ids;
        });
    }

    @Override
    public long countEmbedded(Long postId) {
        return count(Query.of(q -> q.bool(b -> b
                .filter(postQuery(postId))
                .filter(f -> f.exists(e -> e.field("embedding"))))));
    }

    @Override
    public long countByContent(Long postId, String text) {
        return count(Query.of(q -> q.bool(b -> b
                .filter(postQuery(postId))
                .must(m -> m.match(t -> t.field("content").query(text))))));
    }

    @Override
    public HybridHits searchHybrid(SearchScope scope, String text, List<String> clauseNos, float[] vector) {
        return new HybridHits(List.of(), List.of());
    }

    @Override
    public List<ChunkDocument> findRelated(SearchScope scope, List<ChunkDocument> cores) {
        return List.of();
    }

    @Override
    public OptionalDouble findTopVectorScore(Long postId, float[] vector) {
        List<Float> queryVector = new ArrayList<>(vector.length);
        for (float value : vector) {
            queryVector.add(value);
        }
        return call("벡터 검색", () -> {
            var hits = client.search(s -> s.index(INDEX)
                    .knn(k -> k.field("embedding")
                            .queryVector(queryVector)
                            .k(20)
                            .numCandidates(100)
                            .filter(postQuery(postId)))
                    .size(1)
                    .source(c -> c.fetch(false))
                    .allowPartialSearchResults(false), Void.class).hits().hits();
            return hits.isEmpty() ? OptionalDouble.empty() : OptionalDouble.of(hits.getFirst().score());
        });
    }

    @Override
    public void deletePost(Long boardId, Long postId) {
        if (!indexExists()) {
            return;
        }
        // delete_by_query는 검색에 보이는 문서만 지운다
        refresh();
        var response = call("문서 삭제", () -> client.deleteByQuery(d -> d.index(INDEX)
                .query(q -> q.bool(b -> b
                        .filter(f -> f.term(t -> t.field("boardId").value(String.valueOf(boardId))))
                        .filter(postQuery(postId))))
                // 충돌로 중단하지 않고 건수를 받아 아래에서 실패로 처리한다
                .conflicts(Conflicts.Proceed)
                .refresh(true)));
        long conflicts = response.versionConflicts() == null ? 0 : response.versionConflicts();
        boolean rejected = conflicts > 0
                || response.failures().stream().anyMatch(f -> reasonOf(f.status()) == Reason.REJECTED);
        if (rejected || !response.failures().isEmpty() || Boolean.TRUE.equals(response.timedOut())) {
            throw new SearchException(rejected ? Reason.REJECTED : Reason.UNAVAILABLE,
                    "ES 문서 삭제가 남았다: failures=" + response.failures().size() + ", versionConflicts=" + conflicts);
        }
    }

    private boolean indexExists() {
        return call("인덱스 확인", () -> client.indices().exists(e -> e.index(INDEX)).value());
    }

    /** @return 이미 만들어져 있었으면 false */
    private boolean createIndex(String modelProfile) {
        return call("인덱스 생성", () -> {
            try {
                client.indices().create(c -> c.index(INDEX)
                        .settings(s -> s.numberOfShards("1").numberOfReplicas("0"))
                        .mappings(m -> m.withJson(new StringReader(MAPPINGS))
                                .meta("modelProfile", JsonData.of(modelProfile))));
                return true;
            } catch (ElasticsearchException e) {
                if ("resource_already_exists_exception".equals(e.error().type())) {
                    return false;
                }
                throw e;
            }
        });
    }

    private void bulk(List<ChunkDocument> documents) {
        List<BulkOperation> operations = documents.stream()
                .map(document -> BulkOperation.of(o -> o.index(i -> i
                        .index(INDEX)
                        .id(document.documentId())
                        .document(source(document)))))
                .toList();
        var response = call("색인", () -> client.bulk(b -> b.operations(operations)));
        if (!response.errors()) {
            return;
        }
        var failed = response.items().stream().filter(item -> item.error() != null).toList();
        Reason reason = failed.stream().allMatch(item -> reasonOf(item.status()) == Reason.UNAVAILABLE)
                ? Reason.UNAVAILABLE : Reason.REJECTED;
        // error의 reason에는 본문 일부가 들어갈 수 있어 type까지만 쓴다
        String items = failed.stream()
                .limit(REPORTED_ITEMS)
                .map(item -> item.id() + " status=" + item.status() + " type=" + item.error().type())
                .toList()
                .toString();
        throw new SearchException(reason, "ES 색인 실패 " + failed.size() + "건: " + items);
    }

    private static Map<String, Object> source(ChunkDocument document) {
        Map<String, Object> source = new LinkedHashMap<>();
        put(source, "boardId", text(document.boardId()));
        put(source, "postId", text(document.postId()));
        put(source, "chunkId", text(document.chunkId()));
        put(source, "parentId", text(document.parentId()));
        put(source, "type", document.type());
        put(source, "categoryPath", document.categoryPath());
        put(source, "title", document.title());
        put(source, "content", document.content());
        put(source, "breadcrumbText", document.breadcrumbText());
        put(source, "clauseNo", document.clauseNo());
        put(source, "fileId", document.fileId().stream().map(String::valueOf).toList());
        put(source, "sourceAnchor", document.sourceAnchor().stream().map(anchor -> {
            Map<String, Object> value = new LinkedHashMap<>();
            put(value, "sourceKind", anchor.sourceKind());
            put(value, "fileId", text(anchor.fileId()));
            put(value, "pageStart", anchor.pageStart());
            put(value, "pageEnd", anchor.pageEnd());
            return value;
        }).toList());
        put(source, "relations", document.relations().stream().map(relation -> {
            Map<String, Object> value = new LinkedHashMap<>();
            put(value, "targetChunkId", text(relation.targetChunkId()));
            put(value, "relationType", relation.relationType());
            return value;
        }).toList());
        put(source, "effectiveFrom", text(document.effectiveFrom()));
        put(source, "effectiveTo", text(document.effectiveTo()));
        put(source, "embedding", document.embedding());
        return source;
    }

    private static void put(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static Query postQuery(Long postId) {
        return Query.of(q -> q.term(t -> t.field("postId").value(String.valueOf(postId))));
    }

    private long count(Query query) {
        return call("건수 조회", () -> {
            var response = client.count(c -> c.index(INDEX).query(query));
            checkShards("건수 조회", response.shards().failed());
            return response.count();
        });
    }

    private static void checkShards(String operation, Number failed) {
        if (failed != null && failed.intValue() > 0) {
            throw new SearchException(Reason.UNAVAILABLE, "ES " + operation + " 실패: shard " + failed + "개");
        }
    }

    private static Reason reasonOf(int status) {
        return status == 429 || status >= 500 ? Reason.UNAVAILABLE : Reason.REJECTED;
    }

    /** 원인 예외의 message에는 본문 일부가 들어갈 수 있어 cause로 넘기지 않는다. */
    private static <T> T call(String operation, Request<T> request) {
        try {
            return request.send();
        } catch (ElasticsearchException e) {
            throw new SearchException(reasonOf(e.status()),
                    "ES " + operation + " 실패: status=" + e.status() + ", type=" + e.error().type());
        } catch (TransportException e) {
            throw new SearchException(reasonOf(e.statusCode()),
                    "ES " + operation + " 실패: status=" + e.statusCode());
        } catch (IOException e) {
            throw new SearchException(Reason.UNAVAILABLE,
                    "ES " + operation + " 실패: " + e.getClass().getSimpleName());
        }
    }

    @FunctionalInterface
    private interface Request<T> {
        T send() throws IOException;
    }
}
