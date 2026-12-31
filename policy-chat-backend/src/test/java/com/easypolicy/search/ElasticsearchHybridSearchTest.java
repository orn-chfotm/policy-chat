package com.easypolicy.search;

import static com.easypolicy.search.SearchFixtures.chunk;
import static com.easypolicy.search.SearchFixtures.vector;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.easypolicy.ElasticsearchTestConfiguration;
import com.easypolicy.search.adapter.ElasticsearchSearchAdapter;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.HybridHits;
import com.easypolicy.search.port.SearchHit;
import com.easypolicy.search.port.SearchPort;
import com.easypolicy.search.port.SearchScope;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchClientAutoConfiguration;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchConnectionDetails;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchRestClientAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnectionAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.testcontainers.elasticsearch.ElasticsearchContainer;

/** 실제 ES(Basic, Nori)로 BM25·kNN 검색과 관련 청크 조회를 확인한다. 자료는 지어낸 규정이다. */
@SpringBootTest(classes = ElasticsearchHybridSearchTest.Config.class,
        properties = "spring.elasticsearch.uris=http://localhost:1")
class ElasticsearchHybridSearchTest {

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({JacksonAutoConfiguration.class, ElasticsearchRestClientAutoConfiguration.class,
            ElasticsearchClientAutoConfiguration.class, ServiceConnectionAutoConfiguration.class})
    @Import({ElasticsearchTestConfiguration.class, ElasticsearchSearchAdapter.class})
    static class Config {
    }

    private static final LocalDate DATE = LocalDate.of(2026, 6, 15);
    private static final String QUESTION = "화분 돌봄 수당";

    @Autowired
    SearchPort searchPort;

    @Autowired
    ElasticsearchClient client;

    @Autowired
    ElasticsearchContainer container;

    @Autowired
    ElasticsearchConnectionDetails connection;

    @BeforeEach
    void recreateIndex() throws IOException {
        // 인덱스를 지우므로 테스트 컨테이너에 연결됐을 때만 진행한다
        assertThat(connection.getNodes()).singleElement()
                .satisfies(node -> assertThat(node.port()).isEqualTo(container.getMappedPort(9200)));
        client.indices().delete(d -> d.index("regulations-v1").ignoreUnavailable(true));
        searchPort.ensureIndex("bge-m3@test");
    }

    @Test
    void 비활성_글이_더_가까워도_BM25와_kNN_모두_활성_청크를_돌려준다() {
        List<ChunkDocument> documents = new ArrayList<>(LongStream.rangeClosed(1, 130)
                .mapToObj(id -> chunk(2, id).title(QUESTION).content("화분 돌봄 수당 화분 돌봄 수당").cosine(1).build())
                .toList());
        documents.add(chunk(1, 501).content("사무실 비품을 정리하고 남는 시간에 화분 돌봄 일지를 적는다").cosine(0.2).build());
        documents.add(chunk(1, 502).content("복도 청소 순번을 정한 뒤 화분 위치를 확인한다").cosine(0.1).build());
        index(documents);

        HybridHits hits = search(scope(1L), QUESTION, List.of(), vector(1));

        assertThat(ids(hits.lexical())).containsExactlyInAnyOrder(501L, 502L);
        assertThat(ids(hits.dense())).containsExactly(501L, 502L);
    }

    @Test
    void 두_검색은_각각_20건까지이고_여러_활성_글을_함께_찾는다() {
        index(LongStream.rangeClosed(1, 30)
                .mapToObj(id -> chunk(id % 2 == 0 ? 1 : 3, id).content(QUESTION).cosine(0.5).build())
                .toList());

        HybridHits hits = search(scope(1L, 3L), QUESTION, List.of(), vector(1));

        assertThat(hits.lexical()).hasSize(20);
        assertThat(hits.dense()).hasSize(20);
        assertThat(hits.dense()).extracting(hit -> hit.chunk().postId()).contains(1L, 3L);
    }

    @Test
    void 저장한_필드를_그대로_돌려주고_벡터는_읽지_않으며_kNN_점수는_원값이다() {
        ChunkDocument pdf = chunk(1, 10).parent(3).type("EXCEPTION").title("화분 돌봄 수당").content("매달 화분 수를 센다")
                .breadcrumb("생활 안내 > 수당").clauseNo("제7조").pdf(5, 2, 3).relations(11, 12)
                .effective(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)).cosine(0.6).build();
        ChunkDocument manual = chunk(1, 20).content("자전거 거치대 안내").manual().cosine(-0.5).build();
        index(List.of(pdf, manual));

        HybridHits hits = search(scope(1L), QUESTION, List.of(), vector(1));

        assertThat(hits.dense()).extracting(hit -> hit.chunk().chunkId()).containsExactly(10L, 20L);
        assertThat(hits.dense().get(0).score()).isCloseTo(0.8, within(1e-4));
        assertThat(hits.dense().get(1).score()).isCloseTo(0.25, within(1e-4));
        assertThat(hits.dense()).extracting(hit -> hit.chunk().embedding()).containsOnlyNulls();
        assertThat(hits.dense().get(0).chunk()).isEqualTo(withoutEmbedding(pdf));
        assertThat(hits.dense().get(1).chunk()).isEqualTo(withoutEmbedding(manual));
        assertThat(ids(hits.lexical())).containsExactly(10L);
        assertThat(hits.lexical().getFirst().score()).isPositive();
    }

    @Test
    void BM25는_제목_본문_breadcrumb_조항번호_중_하나가_맞아야_한다() {
        index(List.of(
                chunk(1, 1).title("화분").build(),
                chunk(1, 2).content("화분 관리").build(),
                chunk(1, 3).breadcrumb("생활 안내 > 화분").build(),
                chunk(1, 4).clauseNo("제7조").build(),
                chunk(1, 5).content("자전거 거치대 안내").build()));

        HybridHits hits = search(scope(1L), "화분", List.of("제7조"), vector(1));

        assertThat(ids(hits.lexical())).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
    }

    @Test
    void 제목에서_맞은_청크가_본문에서_맞은_청크보다_앞선다() {
        index(List.of(
                chunk(1, 1).title("안내").content("화분 수당").build(),
                chunk(1, 2).title("화분 수당").content("안내").build()));

        HybridHits hits = search(scope(1L), "화분 수당", List.of(), vector(1));

        assertThat(ids(hits.lexical())).containsExactly(2L, 1L);
    }

    @Test
    void 조항_번호가_일치하는_청크가_앞선다() {
        index(List.of(
                chunk(1, 1).content(QUESTION).clauseNo("제70조").build(),
                chunk(1, 2).content(QUESTION).clauseNo("제7조").build()));

        HybridHits hits = search(scope(1L), QUESTION, List.of("제7조"), vector(1));

        assertThat(ids(hits.lexical())).containsExactly(2L, 1L);
    }

    @Test
    void 점수가_같은_결과는_다시_색인해도_순서가_같다() {
        List<ChunkDocument> documents = LongStream.rangeClosed(1, 15)
                .mapToObj(id -> chunk(1, id).content(QUESTION).cosine(0.5).build())
                .toList();
        index(documents);
        HybridHits first = search(scope(1L), QUESTION, List.of(), vector(1));

        // 일부를 같은 값으로 덮어써 ES 내부의 문서 순서를 바꾼다
        index(documents.subList(0, 7).reversed());
        HybridHits second = search(scope(1L), QUESTION, List.of(), vector(1));

        assertThat(first.lexical()).hasSize(15);
        assertThat(first.dense()).hasSize(15);
        assertThat(ids(second.lexical())).isEqualTo(ids(first.lexical()));
        assertThat(ids(second.dense())).isEqualTo(ids(first.dense()));
    }

    @Test
    void 시행일은_시작일을_포함하고_종료일을_제외하며_미지정을_허용한다() {
        List<ChunkDocument> documents = new ArrayList<>(List.of(
                dated(1, DATE, null),
                dated(2, DATE.plusDays(1), null),
                dated(3, null, DATE),
                dated(4, null, DATE.plusDays(1)),
                dated(5, null, null),
                dated(6, DATE.minusDays(10), DATE.plusDays(10))));
        ChunkDocument core = chunk(1, 100).relations(1, 2, 3, 4, 5, 6).build();
        documents.add(core);
        index(documents);
        SearchScope scope = scope(1L);

        HybridHits hits = search(scope, QUESTION, List.of(), vector(1));
        List<ChunkDocument> related = searchPort.findRelated(scope, List.of(core));

        assertThat(ids(hits.lexical())).containsExactlyInAnyOrder(1L, 4L, 5L, 6L);
        assertThat(ids(hits.dense())).containsExactlyInAnyOrder(1L, 4L, 5L, 6L);
        assertThat(related).extracting(ChunkDocument::chunkId).containsExactlyInAnyOrder(1L, 4L, 5L, 6L);
    }

    @Test
    void 관계_대상_부모_표와_예외와_공통_자식_공통_형제만_한_단계_찾는다() {
        ChunkDocument core = chunk(1, 10).parent(1).relations(20).build();
        index(List.of(
                chunk(1, 1).type("GROUP").build(),
                core,
                chunk(1, 20).relations(21).build(),
                chunk(1, 21).build(),
                chunk(1, 11).parent(10).type("TABLE").build(),
                chunk(1, 12).parent(10).type("EXCEPTION").build(),
                chunk(1, 13).parent(10).type("COMMON_RULE").build(),
                chunk(1, 14).parent(10).type("CONTENT").build(),
                chunk(1, 15).parent(14).type("TABLE").build(),
                chunk(1, 16).parent(11).type("EXCEPTION").build(),
                chunk(1, 17).parent(1).type("COMMON_RULE").build(),
                chunk(1, 18).parent(1).type("CONTENT").build(),
                chunk(1, 19).parent(1).type("EXCEPTION").build(),
                chunk(1, 22).parent(1).type("TABLE").build()));

        List<ChunkDocument> related = searchPort.findRelated(scope(1L), List.of(core));

        assertThat(related).extracting(ChunkDocument::chunkId)
                .containsExactlyInAnyOrder(1L, 20L, 11L, 12L, 13L, 17L);
        assertThat(related).extracting(ChunkDocument::embedding).containsOnlyNulls();
    }

    @Test
    void 다른_핵심_청크가_관련_청크에_해당하면_빼지_않고_돌려준다() {
        ChunkDocument first = chunk(1, 10).relations(20).build();
        ChunkDocument second = chunk(1, 20).build();
        ChunkDocument child = chunk(1, 30).parent(10).type("TABLE").build();
        index(List.of(first, second, child));

        List<ChunkDocument> related = searchPort.findRelated(scope(1L), List.of(first, second, child));

        // 10은 핵심 청크 30의 부모라 S-5의 "부모 청크 자신"에 해당한다
        assertThat(related).extracting(ChunkDocument::chunkId).containsExactlyInAnyOrder(10L, 20L, 30L);
    }

    @Test
    void 최상위끼리는_형제로_보지_않는다() {
        ChunkDocument core = chunk(1, 40).build();
        index(List.of(core,
                chunk(1, 41).type("COMMON_RULE").build(),
                chunk(1, 42).parent(40).type("TABLE").build()));

        List<ChunkDocument> related = searchPort.findRelated(scope(1L), List.of(core));

        assertThat(related).extracting(ChunkDocument::chunkId).containsExactly(42L);
    }

    @Test
    void 관련_청크는_핵심_청크와_같은_글에서만_찾고_범위_밖_글은_제외한다() {
        // 지어낸 id를 글마다 겹치게 두어 postId 조건이 빠지면 드러나게 한다
        ChunkDocument first = chunk(1, 10).parent(1).relations(20).build();
        ChunkDocument second = chunk(2, 30).parent(2).relations(31).build();
        index(List.of(first, second,
                chunk(1, 1).build(),
                chunk(1, 20).build(),
                chunk(1, 31).build(),
                chunk(1, 2).build(),
                chunk(2, 2).build(),
                chunk(2, 31).build(),
                chunk(2, 1).build(),
                chunk(2, 20).build(),
                chunk(2, 11).parent(10).type("TABLE").build(),
                chunk(2, 12).parent(1).type("COMMON_RULE").build()));

        List<ChunkDocument> both = searchPort.findRelated(scope(1L, 2L), List.of(first, second));
        List<ChunkDocument> onlyFirst = searchPort.findRelated(scope(1L), List.of(first, second));

        assertThat(both).extracting(ChunkDocument::documentId)
                .containsExactlyInAnyOrder("1:1", "1:20", "2:2", "2:31");
        assertThat(onlyFirst).extracting(ChunkDocument::documentId).containsExactlyInAnyOrder("1:1", "1:20");
    }

    @Test
    void 청크_하나를_저장한_필드_그대로_읽고_벡터는_읽지_않는다() {
        ChunkDocument target = chunk(1, 10).parent(3).type("EXCEPTION").title("화분 돌봄 수당").content("매달 화분 수를 센다")
                .breadcrumb("생활 안내 > 수당").clauseNo("제7조").pdf(5, 2, 3).relations(11, 12)
                .effective(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)).cosine(0.6).build();
        index(List.of(target, chunk(1, 11).cosine(1).build()));

        Optional<ChunkDocument> result = searchPort.findChunk(scope(1L), 1L, 10L);

        assertThat(result).isPresent();
        ChunkDocument found = result.get();

        assertThat(found.embedding()).isNull();
        assertThat(found).isEqualTo(withoutEmbedding(target));
    }

    @Test
    void 청크_조회는_다른_글의_같은_chunkId와_섞이지_않는다() {
        index(List.of(
                chunk(1, 10).content("첫 글").build(),
                chunk(2, 10).content("둘째 글").build(),
                chunk(3, 11).build()));
        SearchScope scope = scope(1L, 2L, 3L);

        assertThat(searchPort.findChunk(scope, 2L, 10L)).map(ChunkDocument::content).contains("둘째 글");
        assertThat(searchPort.findChunk(scope, 1L, 10L)).map(ChunkDocument::content).contains("첫 글");
        assertThat(searchPort.findChunk(scope, 3L, 10L)).isEmpty();
    }

    @Test
    void 범위에_없는_글의_청크는_읽지_않는다() {
        index(List.of(chunk(1, 10).build(), chunk(2, 20).build()));

        assertThat(searchPort.findChunk(scope(1L), 1L, 10L)).isPresent();
        assertThat(searchPort.findChunk(scope(1L), 2L, 20L)).isEmpty();
    }

    @Test
    void 청크_조회도_시행일_조건을_건다() {
        index(List.of(
                dated(1, DATE, null),
                dated(2, DATE.plusDays(1), null),
                dated(3, null, DATE),
                dated(4, null, DATE.plusDays(1))));

        assertThat(LongStream.rangeClosed(1, 4)
                .filter(id -> searchPort.findChunk(scope(1L), 1L, id).isPresent()))
                .containsExactly(1L, 4L);
    }

    private void index(List<ChunkDocument> documents) {
        searchPort.index(documents);
        searchPort.refresh();
    }

    private HybridHits search(SearchScope scope, String text, List<String> clauseNos, float[] queryVector) {
        return searchPort.searchHybrid(scope, text, clauseNos, queryVector);
    }

    private static SearchScope scope(Long... postIds) {
        return new SearchScope(List.of(postIds), DATE);
    }

    private static ChunkDocument dated(long chunkId, LocalDate from, LocalDate to) {
        return chunk(1, chunkId).content(QUESTION).effective(from, to).cosine(0.5).build();
    }

    private static List<Long> ids(List<SearchHit> hits) {
        return hits.stream().map(hit -> hit.chunk().chunkId()).toList();
    }

    private static ChunkDocument withoutEmbedding(ChunkDocument d) {
        return new ChunkDocument(d.boardId(), d.postId(), d.chunkId(), d.parentId(), d.type(), d.categoryPath(),
                d.title(), d.content(), d.breadcrumbText(), d.clauseNo(), d.fileId(), d.sourceAnchor(),
                d.relations(), d.effectiveFrom(), d.effectiveTo(), null);
    }
}
