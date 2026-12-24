package com.easypolicy.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.transport.rest5_client.Rest5ClientTransport;
import co.elastic.clients.transport.rest5_client.low_level.Rest5Client;
import com.easypolicy.ElasticsearchTestConfiguration;
import com.easypolicy.search.adapter.ElasticsearchSearchAdapter;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchException;
import com.easypolicy.search.port.SearchPort;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

/** 실제 ES(Basic, Nori)로 색인, 검증 조회, 삭제를 확인한다. */
// 컨테이너 연결이 적용되지 않아도 PC에서 실행 중인 ES(9200)에 닿지 않게 기본 주소를 막아 둔다
@SpringBootTest(classes = ElasticsearchSearchAdapterTest.Config.class,
        properties = "spring.elasticsearch.uris=http://localhost:1")
class ElasticsearchSearchAdapterTest {

    // @TestConfiguration이면 Spring Boot가 전체 애플리케이션 설정(DB 포함)까지 읽으므로 @Configuration을 쓴다
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration({JacksonAutoConfiguration.class, ElasticsearchRestClientAutoConfiguration.class,
            ElasticsearchClientAutoConfiguration.class, ServiceConnectionAutoConfiguration.class})
    @Import({ElasticsearchTestConfiguration.class, ElasticsearchSearchAdapter.class})
    static class Config {
    }

    private static final String INDEX = "regulations-v1";
    private static final String PROFILE = "bge-m3@test";
    private static final String SECRET = "비밀본문";

    @Autowired
    SearchPort searchPort;

    @Autowired
    ElasticsearchClient client;

    @Autowired
    ElasticsearchContainer container;

    @Autowired
    ElasticsearchConnectionDetails connection;

    @BeforeEach
    void deleteIndex() throws IOException {
        // 인덱스를 지우므로 테스트 컨테이너에 연결됐을 때만 진행한다
        assertThat(connection.getNodes()).singleElement()
                .satisfies(node -> assertThat(node.port()).isEqualTo(container.getMappedPort(9200)));
        client.indices().delete(d -> d.index(INDEX).ignoreUnavailable(true));
    }

    @Test
    void 라이선스는_basic이고_active다() throws IOException {
        var license = client.license().get().license();

        assertThat(license.type().jsonValue()).isEqualTo("basic");
        assertThat(license.status().jsonValue()).isEqualTo("active");
    }

    @Test
    void 계약과_같은_mapping으로_인덱스를_만든다() throws IOException {
        searchPort.ensureIndex(PROFILE);

        assertThat(client.indices().exists(e -> e.index(INDEX)).value()).isTrue();
        var mapping = client.indices().getMapping(g -> g.index(INDEX)).get(INDEX).mappings();
        assertThat(mapping.dynamic().jsonValue()).isEqualTo("strict");
        assertThat(mapping.meta().get("modelProfile").to(String.class)).isEqualTo(PROFILE);
        var properties = mapping.properties();
        assertThat(properties.keySet()).containsExactlyInAnyOrder("boardId", "postId", "chunkId", "parentId", "type",
                "categoryPath", "title", "content", "breadcrumbText", "clauseNo", "fileId", "sourceAnchor",
                "relations", "effectiveFrom", "effectiveTo", "embedding");
        for (String name : List.of("boardId", "postId", "chunkId", "parentId", "type", "categoryPath", "clauseNo",
                "fileId")) {
            assertThat(properties.get(name).isKeyword()).as(name).isTrue();
            assertThat(properties.get(name).keyword().ignoreAbove()).as(name).isNull();
        }
        for (String name : List.of("title", "content", "breadcrumbText")) {
            assertThat(properties.get(name).text().analyzer()).as(name).isEqualTo("nori");
        }
        for (String name : List.of("sourceAnchor", "relations")) {
            assertThat(properties.get(name).object().enabled()).as(name).isFalse();
        }
        for (String name : List.of("effectiveFrom", "effectiveTo")) {
            assertThat(properties.get(name).date().format()).as(name).isEqualTo("strict_date");
        }
        var embedding = properties.get("embedding").denseVector();
        assertThat(embedding.dims()).isEqualTo(1024);
        assertThat(embedding.index()).isTrue();
        assertThat(embedding.similarity().jsonValue()).isEqualTo("cosine");
        assertThat(embedding.indexOptions().type().jsonValue()).isEqualTo("hnsw");
        assertThat(embedding.indexOptions().m()).isEqualTo(16);
        assertThat(embedding.indexOptions().efConstruction()).isEqualTo(100);
        var settings = client.indices().getSettings(g -> g.index(INDEX)).get(INDEX).settings().index();
        assertThat(settings.numberOfShards()).isEqualTo("1");
        assertThat(settings.numberOfReplicas()).isEqualTo("0");
    }

    @Test
    void 같은_profile은_통과하고_다른_profile은_거부한다() {
        searchPort.ensureIndex(PROFILE);

        assertThatCode(() -> searchPort.ensureIndex(PROFILE)).doesNotThrowAnyException();
        SearchException e = catchThrowableOfType(SearchException.class, () -> searchPort.ensureIndex("other"));
        assertThat(e).isNotNull();
        assertThat(e.getReason()).isEqualTo(SearchException.Reason.PROFILE_MISMATCH);
    }

    @Test
    void 색인한_필드_값이_저장되고_다시_넣어도_건수가_같다() throws IOException {
        searchPort.ensureIndex(PROFILE);
        var full = new ChunkDocument(1L, 2L, 3L, 4L, "EXCEPTION", List.of("휴가규정", "경조사 휴가"), "제12조 경조사 휴가",
                "부모 사망 시 휴가를 준다", "복지규정 > 휴가규정", "12", List.of(7L),
                List.of(new ChunkDocument.SourceAnchor("PDF", 7L, 12, 13),
                        new ChunkDocument.SourceAnchor("MANUAL", null, null, null)),
                List.of(new ChunkDocument.Relation(31L, "EXCEPTION")),
                LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), vector(0));
        var sparse = document(1, 2, 5, "본문", null);

        searchPort.index(List.of(full, sparse));
        searchPort.index(List.of(full, sparse));
        searchPort.refresh();

        assertThat(searchPort.findDocumentIds(2L)).containsExactlyInAnyOrder("2:3", "2:5");
        assertThat(client.count(c -> c.index(INDEX)).count()).isEqualTo(2);
        Map<?, ?> source = client.get(g -> g.index(INDEX).id("2:3"), Map.class).source();
        assertThat(source.get("boardId")).isEqualTo("1");
        assertThat(source.get("postId")).isEqualTo("2");
        assertThat(source.get("chunkId")).isEqualTo("3");
        assertThat(source.get("parentId")).isEqualTo("4");
        assertThat(source.get("type")).isEqualTo("EXCEPTION");
        assertThat(source.get("categoryPath")).isEqualTo(List.of("휴가규정", "경조사 휴가"));
        assertThat(source.get("title")).isEqualTo("제12조 경조사 휴가");
        assertThat(source.get("content")).isEqualTo("부모 사망 시 휴가를 준다");
        assertThat(source.get("breadcrumbText")).isEqualTo("복지규정 > 휴가규정");
        assertThat(source.get("clauseNo")).isEqualTo("12");
        assertThat(source.get("fileId")).isEqualTo(List.of("7"));
        assertThat(source.get("sourceAnchor")).isEqualTo(List.of(
                Map.of("sourceKind", "PDF", "fileId", "7", "pageStart", 12, "pageEnd", 13),
                Map.of("sourceKind", "MANUAL")));
        assertThat(source.get("relations"))
                .isEqualTo(List.of(Map.of("targetChunkId", "31", "relationType", "EXCEPTION")));
        assertThat(source.get("effectiveFrom")).isEqualTo("2026-01-01");
        assertThat(source.get("effectiveTo")).isEqualTo("2027-01-01");
    }

    @Test
    void 한국어는_조사를_떼고_검색되며_대상_글만_센다() {
        searchPort.ensureIndex(PROFILE);
        searchPort.index(List.of(
                document(1, 10, 1, "경조사 휴가를 신청한다", null),
                document(1, 11, 2, "경조사 휴가를 신청한다", null)));
        searchPort.refresh();

        assertThat(searchPort.countByContent(10L, "휴가는")).isEqualTo(1);
        assertThat(searchPort.countByContent(10L, "출장비")).isZero();
    }

    @Test
    void 벡터_문서_수와_같은_벡터의_점수를_대상_글에서_구한다() {
        searchPort.ensureIndex(PROFILE);
        searchPort.index(List.of(
                document(1, 10, 1, "가", vector(0)),
                document(1, 10, 2, "나", vector(1)),
                document(1, 10, 3, "다", null),
                document(1, 11, 4, "라", vector(2))));
        searchPort.refresh();

        assertThat(searchPort.countEmbedded(10L)).isEqualTo(2);
        assertThat(searchPort.findTopVectorScore(10L, vector(0)).orElse(0)).isGreaterThanOrEqualTo(0.99);
        // 같은 벡터가 다른 글에만 있으면 직교 벡터의 점수(0.5)가 1위다
        assertThat(searchPort.findTopVectorScore(10L, vector(2)).orElse(1)).isLessThan(0.99);
        assertThat(searchPort.findTopVectorScore(99L, vector(0))).isEmpty();
    }

    @Test
    void 일부_문서만_실패해도_예외다() {
        searchPort.ensureIndex(PROFILE);
        var bad = document(1, 10, 2, SECRET, new float[] {1f, 2f});

        SearchException e = catchThrowableOfType(SearchException.class,
                () -> searchPort.index(List.of(document(1, 10, 1, "정상", vector(0)), bad)));

        assertThat(e).isNotNull();
        assertThat(e.getReason()).isEqualTo(SearchException.Reason.REJECTED);
        assertThat(e.getMessage()).contains("10:2").doesNotContain(SECRET);
        assertThat(e.getCause()).isNull();
    }

    @Test
    void 인덱스가_없으면_색인하지_않고_만들지도_않는다() throws IOException {
        SearchException e = catchThrowableOfType(SearchException.class,
                () -> searchPort.index(List.of(document(1, 10, 1, "본문", null))));

        assertThat(e).isNotNull();
        assertThat(e.getReason()).isEqualTo(SearchException.Reason.REJECTED);
        assertThat(client.indices().exists(x -> x.index(INDEX)).value()).isFalse();
    }

    @Test
    void 문서_id는_한_번의_조회_크기를_넘어도_모두_돌려준다() {
        searchPort.ensureIndex(PROFILE);
        List<ChunkDocument> documents = new ArrayList<>(LongStream.rangeClosed(1, 1203)
                .mapToObj(chunkId -> document(1, 10, chunkId, "본문", null))
                .toList());
        documents.add(document(1, 11, 9999, "본문", null));
        searchPort.index(documents);
        searchPort.refresh();

        Set<String> ids = searchPort.findDocumentIds(10L);

        assertThat(ids).hasSize(1203).contains("10:1", "10:1203").doesNotContain("11:9999");
    }

    @Test
    void refresh하지_않은_문서도_게시판과_글이_모두_같을_때만_지운다() throws IOException {
        searchPort.ensureIndex(PROFILE);
        searchPort.index(List.of(
                document(1, 10, 1, "본문", null),
                document(1, 11, 2, "본문", null),
                document(2, 12, 3, "본문", null)));

        searchPort.deletePost(2L, 10L);
        searchPort.deletePost(1L, 12L);
        searchPort.refresh();
        assertThat(client.count(c -> c.index(INDEX)).count()).isEqualTo(3);

        searchPort.index(List.of(document(1, 10, 4, "본문", null)));
        searchPort.deletePost(1L, 10L);

        assertThat(client.count(c -> c.index(INDEX)).count()).isEqualTo(2);
        assertThat(searchPort.findDocumentIds(10L)).isEmpty();
        assertThat(searchPort.findDocumentIds(11L)).containsExactly("11:2");
    }

    @Test
    void 인덱스가_없으면_삭제는_아무것도_하지_않는다() throws IOException {
        assertThatCode(() -> searchPort.deletePost(1L, 10L)).doesNotThrowAnyException();
        assertThat(client.indices().exists(x -> x.index(INDEX)).value()).isFalse();
    }

    @Test
    void ES에_연결할_수_없으면_UNAVAILABLE이다() throws IOException {
        // 1번 포트는 아무도 듣지 않는다
        try (var transport = new Rest5ClientTransport(
                Rest5Client.builder(URI.create("http://localhost:1")).build(),
                new co.elastic.clients.json.jackson.Jackson3JsonpMapper())) {
            SearchPort unreachable = new ElasticsearchSearchAdapter(new ElasticsearchClient(transport));

            for (org.assertj.core.api.ThrowableAssert.ThrowingCallable call
                    : List.<org.assertj.core.api.ThrowableAssert.ThrowingCallable>of(
                    () -> unreachable.ensureIndex(PROFILE),
                    () -> unreachable.index(List.of(document(1, 10, 1, SECRET, null))),
                    () -> unreachable.deletePost(1L, 10L))) {
                SearchException e = catchThrowableOfType(SearchException.class, call);
                assertThat(e).isNotNull();
                assertThat(e.getReason()).isEqualTo(SearchException.Reason.UNAVAILABLE);
                assertThat(e.getMessage()).doesNotContain(SECRET);
            }
        }
    }

    private static ChunkDocument document(long boardId, long postId, long chunkId, String content, float[] embedding) {
        return new ChunkDocument(boardId, postId, chunkId, null, "BODY", List.of(), "제목", content, "게시판", null,
                List.of(), List.of(), List.of(), null, null, embedding);
    }

    /** 한 축만 1인 단위 벡터. 축이 다르면 직교한다. */
    private static float[] vector(int axis) {
        float[] vector = new float[1024];
        vector[axis] = 1f;
        return vector;
    }
}
