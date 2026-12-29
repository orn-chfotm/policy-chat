package com.easypolicy.search.adapter;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Conflicts;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOptions;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import co.elastic.clients.elasticsearch.core.msearch.MultiSearchResponseItem;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.json.JsonData;
import co.elastic.clients.transport.TransportException;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.HybridHits;
import com.easypolicy.search.port.SearchHit;
import com.easypolicy.search.port.SearchScope;
import com.easypolicy.search.port.SearchException;
import com.easypolicy.search.port.SearchException.Reason;
import com.easypolicy.search.port.SearchPort;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    private static final int SEARCH_SIZE = 20;
    private static final int NUM_CANDIDATES = 100;
    // 조항 번호가 일치하면 본문 낱말만 맞은 청크보다 앞서게 하는 값. 실제 규정으로 조정한 값은 아니다
    private static final float CLAUSE_NO_BOOST = 10f;
    // 핵심 청크 5개의 관계, 자식, 형제를 넉넉히 담는 상한
    private static final int RELATED_LIMIT = 1000;
    // keyword 필드라 사전 순이다. 순서가 실행마다 같으면 된다
    private static final List<SortOptions> CHUNK_ORDER = List.of(
            SortOptions.of(o -> o.field(f -> f.field("postId").order(SortOrder.Asc))),
            SortOptions.of(o -> o.field(f -> f.field("chunkId").order(SortOrder.Asc))));
    private static final List<SortOptions> HIT_ORDER = List.of(
            SortOptions.of(o -> o.score(s -> s.order(SortOrder.Desc))),
            CHUNK_ORDER.get(0),
            CHUNK_ORDER.get(1));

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
        if (scope.postIds().isEmpty()) {
            return new HybridHits(List.of(), List.of());
        }
        List<Query> filters = scopeFilters(scope);
        Query lexical = lexicalQuery(filters, text, clauseNos);
        List<Float> queryVector = queryVector(vector);
        return call("검색", () -> {
            var responses = client.msearch(m -> m.index(INDEX)
                    .searches(s -> s
                            .header(h -> h.allowPartialSearchResults(false))
                            .body(b -> b.query(lexical)
                                    .size(SEARCH_SIZE)
                                    .sort(HIT_ORDER)
                                    // 정렬 기준을 지정해도 _score를 돌려받는다
                                    .trackScores(true)
                                    .source(c -> c.filter(f -> f.excludes("embedding")))))
                    .searches(s -> s
                            .header(h -> h.allowPartialSearchResults(false))
                            .body(b -> b.knn(k -> k.field("embedding")
                                            .queryVector(queryVector)
                                            .k(SEARCH_SIZE)
                                            .numCandidates(NUM_CANDIDATES)
                                            .filter(filters))
                                    .size(SEARCH_SIZE)
                                    .sort(HIT_ORDER)
                                    .trackScores(true)
                                    .source(c -> c.filter(f -> f.excludes("embedding"))))),
                    ChunkDocument.class).responses();
            checkItems(responses);
            return new HybridHits(hits(responses.get(0)), hits(responses.get(1)));
        });
    }

    @Override
    public List<ChunkDocument> findRelated(SearchScope scope, List<ChunkDocument> cores) {
        if (scope.postIds().isEmpty() || cores.isEmpty()) {
            return List.of();
        }
        Query query = Query.of(q -> q.bool(b -> b
                .filter(scopeFilters(scope))
                .should(cores.stream().map(ElasticsearchSearchAdapter::relatedQuery).toList())
                .minimumShouldMatch("1")));
        return call("관련 청크 조회", () -> {
            var response = client.search(s -> s.index(INDEX)
                    .query(query)
                    .size(RELATED_LIMIT)
                    // 상한에 걸려도 같은 청크가 남게 순서를 고정한다
                    .sort(CHUNK_ORDER)
                    .source(c -> c.filter(f -> f.excludes("embedding")))
                    .allowPartialSearchResults(false), ChunkDocument.class);
            checkShards("관련 청크 조회", response.shards().failed());
            return response.hits().hits().stream().map(Hit::source).toList();
        });
    }

    @Override
    public Optional<ChunkDocument> findChunk(SearchScope scope, Long postId, Long chunkId) {
        if (scope.postIds().isEmpty()) {
            return Optional.empty();
        }
        Query query = Query.of(q -> q.bool(b -> b
                .filter(scopeFilters(scope))
                .filter(postQuery(postId))
                .filter(termQuery("chunkId", chunkId))));
        return call("청크 조회", () -> {
            var response = client.search(s -> s.index(INDEX)
                    .query(query)
                    .size(1)
                    .source(c -> c.filter(f -> f.excludes("embedding")))
                    .allowPartialSearchResults(false), ChunkDocument.class);
            checkShards("청크 조회", response.shards().failed());
            return response.hits().hits().stream().map(Hit::source).findFirst();
        });
    }

    @Override
    public OptionalDouble findTopVectorScore(Long postId, float[] vector) {
        List<Float> queryVector = queryVector(vector);
        return call("벡터 검색", () -> {
            var hits = client.search(s -> s.index(INDEX)
                    .knn(k -> k.field("embedding")
                            .queryVector(queryVector)
                            .k(SEARCH_SIZE)
                            .numCandidates(NUM_CANDIDATES)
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

    /** 발행 중인 글과 시행일 조건. 시작일은 당일을 포함하고 종료일은 당일을 제외하며, 없는 값은 제한하지 않는다. */
    private static List<Query> scopeFilters(SearchScope scope) {
        String date = scope.date().toString();
        return List.of(
                termsQuery("postId", scope.postIds()),
                missingOr("effectiveFrom",
                        Query.of(q -> q.range(r -> r.date(d -> d.field("effectiveFrom").lte(date))))),
                missingOr("effectiveTo",
                        Query.of(q -> q.range(r -> r.date(d -> d.field("effectiveTo").gt(date))))));
    }

    private static Query missingOr(String field, Query condition) {
        return Query.of(q -> q.bool(b -> b
                .should(s -> s.bool(n -> n.mustNot(m -> m.exists(e -> e.field(field)))))
                .should(condition)
                .minimumShouldMatch("1")));
    }

    private static Query lexicalQuery(List<Query> filters, String text, List<String> clauseNos) {
        return Query.of(q -> q.bool(b -> {
            b.filter(filters)
                    .should(s -> s.multiMatch(m -> m.query(text).fields("title^2", "content", "breadcrumbText")))
                    .minimumShouldMatch("1");
            if (!clauseNos.isEmpty()) {
                b.should(s -> s.terms(t -> t.field("clauseNo")
                        .terms(v -> v.value(clauseNos.stream().map(FieldValue::of).toList()))
                        .boost(CLAUSE_NO_BOOST)));
            }
            return b;
        }));
    }

    /** 핵심 청크 하나의 관련 청크 조건. 모두 핵심 청크와 같은 글 안에서 찾는다. */
    private static Query relatedQuery(ChunkDocument core) {
        List<Long> linked = new ArrayList<>(core.relations().stream()
                .map(ChunkDocument.Relation::targetChunkId)
                .toList());
        if (core.parentId() != null) {
            linked.add(core.parentId());
        }
        List<Query> conditions = new ArrayList<>();
        if (!linked.isEmpty()) {
            conditions.add(termsQuery("chunkId", linked));
        }
        conditions.add(Query.of(q -> q.bool(b -> b
                .filter(termQuery("parentId", core.chunkId()))
                .filter(termsQuery("type", ChunkDocument.EXTENSION_CHILD_TYPES)))));
        if (core.parentId() != null) {
            conditions.add(Query.of(q -> q.bool(b -> b
                    .filter(termQuery("parentId", core.parentId()))
                    .filter(termQuery("type", ChunkDocument.COMMON_RULE_TYPE))
                    .mustNot(termQuery("chunkId", core.chunkId())))));
        }
        return Query.of(q -> q.bool(b -> b
                .filter(postQuery(core.postId()))
                .filter(f -> f.bool(any -> any.should(conditions).minimumShouldMatch("1")))));
    }

    private static Query termQuery(String field, Object value) {
        return Query.of(q -> q.term(t -> t.field(field).value(value.toString())));
    }

    private static Query termsQuery(String field, Collection<?> values) {
        return Query.of(q -> q.terms(t -> t.field(field)
                .terms(v -> v.value(values.stream().map(value -> FieldValue.of(value.toString())).toList()))));
    }

    private static List<Float> queryVector(float[] vector) {
        List<Float> values = new ArrayList<>(vector.length);
        for (float value : vector) {
            values.add(value);
        }
        return values;
    }

    /** 검색 하나라도 실패했거나 일부 shard가 실패했으면 결과를 쓰지 않는다. */
    private static void checkItems(List<MultiSearchResponseItem<ChunkDocument>> responses) {
        var failures = responses.stream()
                .filter(MultiSearchResponseItem::isFailure)
                .map(MultiSearchResponseItem::failure)
                .toList();
        if (!failures.isEmpty()) {
            Reason reason = failures.stream().allMatch(f -> reasonOf(f.status()) == Reason.UNAVAILABLE)
                    ? Reason.UNAVAILABLE : Reason.REJECTED;
            // error의 reason에는 질문 일부가 들어갈 수 있어 type까지만 쓴다
            throw new SearchException(reason, "ES 검색 실패: " + failures.stream()
                    .map(f -> "status=" + f.status() + " type=" + f.error().type())
                    .toList());
        }
        responses.forEach(response -> checkShards("검색", response.result().shards().failed()));
    }

    private static List<SearchHit> hits(MultiSearchResponseItem<ChunkDocument> response) {
        return response.result().hits().hits().stream()
                .map(hit -> new SearchHit(hit.source(), hit.score()))
                .toList();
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
