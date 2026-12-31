package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static com.easypolicy.search.SearchFixtures.vector;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.easypolicy.ApiTest;
import com.easypolicy.ElasticsearchTestConfiguration;
import com.easypolicy.ai.port.EmbeddingPort;
import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.chat.dto.RetrievedContext;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchPort;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchConnectionDetails;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.elasticsearch.ElasticsearchContainer;

/** 실제 PostgreSQL의 활성 글과 실제 ES로 검색 전체를 확인한다. 임베딩만 mock이고 자료는 지어낸 규정이다. */
@Import(ElasticsearchTestConfiguration.class)
class RetrievalIntegrationTest extends ApiTest {

    private static final String QUESTION = "화분 돌봄 수당";
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @MockitoBean
    EmbeddingPort embeddingPort;

    @MockitoSpyBean
    SearchPort searchPort;

    // UTC로는 전날이고 서울로는 TODAY인 시각
    @TestBean
    Clock clock;

    @Autowired
    RetrievalService retrievalService;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ElasticsearchClient client;

    @Autowired
    ElasticsearchContainer container;

    @Autowired
    ElasticsearchConnectionDetails connection;

    private final List<Boolean> transactionActive = new ArrayList<>();

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-06-14T15:30:00Z"), ZoneOffset.UTC);
    }

    @BeforeEach
    void reset() throws IOException {
        // 인덱스를 지우므로 테스트 컨테이너에 연결됐을 때만 진행한다
        assertThat(connection.getNodes()).singleElement()
                .satisfies(node -> assertThat(node.port()).isEqualTo(container.getMappedPort(9200)));
        client.indices().delete(d -> d.index("regulations-v1").ignoreUnavailable(true));
        searchPort.ensureIndex("bge-m3@test");
        jdbc.update("update boards set active_post_id = null");
        when(embeddingPort.embed(anyList())).thenAnswer(invocation -> {
            transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive());
            return List.of(vector(1));
        });
    }

    @Test
    void 활성_글이_없으면_임베딩과_검색을_부르지_않고_발행하면_찾는다() throws Exception {
        long boardId = createBoard();
        long postId = post(boardId);
        index(chunk(postId, 1).content(QUESTION).cosine(0.6).build());

        RetrievedContext before = retrievalService.retrieve(QUESTION);

        assertThat(before.chunks()).isEmpty();
        assertThat(before.topVectorScore()).isNull();
        verify(embeddingPort, never()).embed(anyList());
        verify(searchPort, never()).searchHybrid(any(), any(), anyList(), any());
        verify(searchPort, never()).findRelated(any(), anyList());

        activate(boardId, postId);
        RetrievedContext after = retrievalService.retrieve(QUESTION);

        assertThat(ids(after)).containsExactly(1L);
        assertThat(transactionActive).containsExactly(false);
    }

    @Test
    void 비활성_글의_청크가_더_많고_가까워도_활성_청크를_찾는다() throws Exception {
        long boardId = createBoard();
        long oldPost = post(boardId);
        long newPost = post(boardId);
        activate(boardId, newPost);
        List<ChunkDocument> documents = new ArrayList<>(LongStream.rangeClosed(1, 130)
                .mapToObj(id -> chunk(oldPost, id).title(QUESTION).content(QUESTION).cosine(1).build())
                .toList());
        documents.add(chunk(newPost, 501).content("남는 시간에 화분 돌봄 일지를 적는다").cosine(0.2).build());
        index(documents.toArray(ChunkDocument[]::new));

        RetrievedContext result = retrievalService.retrieve(QUESTION);

        assertThat(ids(result)).containsExactly(501L);
        assertThat(result.topVectorScore()).isCloseTo(0.6, within(1e-4));
    }

    @Test
    void 이전_글은_관계가_가리켜도_나오지_않고_INACTIVE_게시판의_활성_글은_나온다() throws Exception {
        long boardId = createBoard();
        long oldPost = post(boardId);
        long newPost = post(boardId);
        activate(boardId, newPost);
        long inactiveBoard = createBoard();
        long inactivePost = post(inactiveBoard);
        activate(inactiveBoard, inactivePost);
        jdbc.update("update boards set status = 'INACTIVE' where board_id = ?", inactiveBoard);
        index(chunk(oldPost, 1).content(QUESTION).cosine(1).build(),
                chunk(newPost, 2).content(QUESTION).relations(1).cosine(0.6).build(),
                chunk(inactivePost, 3).content(QUESTION).cosine(0.5).build());

        RetrievedContext result = retrievalService.retrieve(QUESTION);

        assertThat(ids(result)).containsExactlyInAnyOrder(2L, 3L);
    }

    @Test
    void 서울_날짜로_시행일을_판정한다() throws Exception {
        long postId = activePost();
        index(chunk(postId, 1).content(QUESTION).effective(TODAY, null).cosine(0.6).build(),
                chunk(postId, 2).content(QUESTION).effective(TODAY.plusDays(1), null).cosine(0.9).build(),
                chunk(postId, 3).content(QUESTION).effective(null, TODAY).cosine(0.9).build(),
                chunk(postId, 4).content(QUESTION).effective(null, TODAY.plusDays(1)).cosine(0.5).build());

        RetrievedContext result = retrievalService.retrieve(QUESTION);

        assertThat(ids(result)).containsExactlyInAnyOrder(1L, 4L);
        assertThat(result.topVectorScore()).isCloseTo(0.8, within(1e-4));
    }

    @Test
    void 질문의_조항_번호가_일치하는_청크가_1위다() throws Exception {
        long postId = activePost();
        index(chunk(postId, 1).content("수당 안내").clauseNo("제70조").build(),
                chunk(postId, 2).content("수당 안내").clauseNo("제7조").build());

        RetrievedContext result = retrievalService.retrieve("7조 수당 안내");

        assertThat(ids(result)).containsExactly(2L, 1L);
    }

    @Test
    void 관련_청크는_핵심_뒤에_점수_없이_붙는다() throws Exception {
        long postId = activePost();
        // 벡터가 없고 질문과 겹치는 낱말이 없는 청크는 관계로만 나온다
        index(chunk(postId, 1).title("자전거").content("거치대 안내").build(),
                chunk(postId, 10).parent(1).content(QUESTION).relations(30).cosine(0.6).build(),
                chunk(postId, 20).parent(10).type("TABLE").title("금액표").content("삼천 원").build(),
                chunk(postId, 30).title("복장").content("편한 옷").build());

        RetrievedContext result = retrievalService.retrieve(QUESTION);

        assertThat(ids(result)).containsExactly(10L, 30L, 20L, 1L);
        assertThat(result.chunks()).extracting(ContextChunk::core).containsExactly(true, false, false, false);
        assertThat(result.chunks()).extracting(ContextChunk::vectorScore).containsExactly(
                result.topVectorScore(), null, null, null);
        assertThat(result.topVectorScore()).isCloseTo(0.8, within(1e-4));
    }

    @Test
    void 출처와_점수를_담고_상위_5개_밖의_kNN_1위_점수를_돌려준다() throws Exception {
        long postId = activePost();
        List<ChunkDocument> documents = new ArrayList<>();
        // kNN 1위지만 BM25에는 없어 RRF에서 밀린다
        documents.add(chunk(postId, 99).title("자전거").content("거치대 안내").cosine(1).build());
        documents.add(chunk(postId, 1).title(QUESTION).content(QUESTION).pdf(5, 2, 3).clauseNo("제7조")
                .effective(TODAY, TODAY.plusDays(30)).cosine(0.6).build());
        documents.add(chunk(postId, 2).content(QUESTION).manual().cosine(0.6).build());
        for (long id = 3; id <= 5; id++) {
            documents.add(chunk(postId, id).content(QUESTION).cosine(0.6).build());
        }
        index(documents.toArray(ChunkDocument[]::new));

        RetrievedContext result = retrievalService.retrieve(QUESTION);

        assertThat(ids(result)).containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L);
        assertThat(result.topVectorScore()).isCloseTo(1.0, within(1e-4));
        assertThat(result.chunks()).extracting(ContextChunk::vectorScore)
                .allSatisfy(score -> assertThat(score).isCloseTo(0.8, within(1e-4)));
        ChunkDocument pdf = find(result, 1);
        assertThat(pdf.sourceAnchor()).containsExactly(new ChunkDocument.SourceAnchor("PDF", 5L, 2, 3));
        assertThat(pdf.fileId()).containsExactly(5L);
        assertThat(pdf.title()).isEqualTo(QUESTION);
        assertThat(pdf.clauseNo()).isEqualTo("제7조");
        assertThat(pdf.breadcrumbText()).isEqualTo("생활 안내");
        assertThat(pdf.effectiveFrom()).isEqualTo(TODAY);
        assertThat(pdf.effectiveTo()).isEqualTo(TODAY.plusDays(30));
        assertThat(find(result, 2).sourceAnchor())
                .containsExactly(new ChunkDocument.SourceAnchor("MANUAL", null, null, null));
    }

    @Test
    void 고른_청크는_활성_글에서_관련_청크와_함께_읽고_임베딩하지_않는다() throws Exception {
        long postId = activePost();
        index(chunk(postId, 10).content(QUESTION).clauseNo("제7조").relations(30).cosine(0.6).build(),
                chunk(postId, 30).title("복장").content("편한 옷").build(),
                chunk(postId, 40).content(QUESTION).cosine(1).build());

        assertThat(retrievalService.isSelectable(postId, 10L)).isTrue();
        RetrievedContext result = retrievalService.retrieveSelected(postId, 10L).orElseThrow();

        assertThat(ids(result)).containsExactly(10L, 30L);
        assertThat(result.chunks()).extracting(ContextChunk::core).containsExactly(true, false);
        assertThat(result.chunks()).extracting(ContextChunk::vectorScore).containsOnlyNulls();
        assertThat(result.topVectorScore()).isNull();
        assertThat(result.clauseMatched()).isFalse();
        verify(embeddingPort, never()).embed(anyList());
        verify(searchPort, never()).searchHybrid(any(), any(), anyList(), any());
    }

    @Test
    void 비활성_글이거나_시행_중이_아니거나_없는_청크는_고를_수_없다() throws Exception {
        long boardId = createBoard();
        long oldPost = post(boardId);
        long newPost = post(boardId);
        activate(boardId, newPost);
        index(chunk(oldPost, 1).content(QUESTION).build(),
                chunk(newPost, 2).content(QUESTION).effective(TODAY.plusDays(1), null).build(),
                chunk(newPost, 3).content(QUESTION).effective(null, TODAY).build(),
                chunk(newPost, 4).content(QUESTION).effective(TODAY, TODAY.plusDays(1)).build());

        assertThat(retrievalService.isSelectable(newPost, 4L)).isTrue();
        assertThat(retrievalService.retrieveSelected(newPost, 4L)).isPresent();
        for (long[] target : new long[][] {{oldPost, 1}, {newPost, 1}, {newPost, 2}, {newPost, 3}, {newPost, 99}}) {
            assertThat(retrievalService.isSelectable(target[0], target[1])).isFalse();
            assertThat(retrievalService.retrieveSelected(target[0], target[1])).isEmpty();
        }
    }

    @Test
    void 활성_글이_바뀌면_재확인에_실패한다() throws Exception {
        long boardId = createBoard();
        long oldPost = post(boardId);
        long newPost = post(boardId);
        activate(boardId, oldPost);
        List<ChunkDocument> chunks = List.of(chunk(oldPost, 1).build());

        assertThat(retrievalService.isStillValid(chunks)).isTrue();
        activate(boardId, newPost);

        assertThat(retrievalService.isStillValid(chunks)).isFalse();
    }

    private long post(long boardId) throws Exception {
        return readNumber(postJson("{\"title\":\"생활 안내\"}", "/api/boards/{id}/posts", boardId), "$.data.id");
    }

    private long activePost() throws Exception {
        long boardId = createBoard();
        long postId = post(boardId);
        activate(boardId, postId);
        return postId;
    }

    private void activate(long boardId, long postId) {
        jdbc.update("update boards set active_post_id = ? where board_id = ?", postId, boardId);
    }

    private void index(ChunkDocument... documents) {
        searchPort.index(List.of(documents));
        searchPort.refresh();
    }

    private static List<Long> ids(RetrievedContext context) {
        return context.chunks().stream().map(c -> c.chunk().chunkId()).toList();
    }

    private static ChunkDocument find(RetrievedContext context, long chunkId) {
        return context.chunks().stream().map(ContextChunk::chunk).filter(c -> c.chunkId() == chunkId)
                .findFirst().orElseThrow();
    }
}
