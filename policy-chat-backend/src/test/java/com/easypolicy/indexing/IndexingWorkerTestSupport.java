package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.easypolicy.ElasticsearchTestConfiguration;
import com.easypolicy.ai.port.EmbeddingPort;
import com.easypolicy.indexing.service.IndexingExecutionService;
import com.easypolicy.indexing.service.IndexingWorker;
import com.easypolicy.search.port.SearchPort;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchConnectionDetails;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.elasticsearch.ElasticsearchContainer;

/**
 * 색인 Worker 테스트의 공통 설정. 실제 PostgreSQL과 ES를 쓰고 임베딩만 mock으로 바꾼다. 모든 Worker 테스트가 같은
 * 컨텍스트와 컨테이너를 함께 쓰므로 테스트마다 작업, 정리 기록, 인덱스를 지운다.
 */
@Import(ElasticsearchTestConfiguration.class)
@TestPropertySource(properties = "easy-policy.indexing.retry-delay=10ms")
abstract class IndexingWorkerTestSupport extends IndexingTestSupport {

    protected static final String INDEX = "regulations-v1";
    protected static final String PROFILE = "bge-m3@sha256:test/1024/v1";
    /** 새로 발행하는 글의 본문에 넣는다. 실패 원인에 나오면 안 된다. */
    protected static final String SECRET = "비밀본문";

    @MockitoBean
    protected EmbeddingPort embeddingPort;

    /** 실패를 주입할 때만 바꾼다. 바꾸지 않으면 실제 ES를 부른다. */
    @MockitoSpyBean
    protected SearchPort searchPort;

    @Autowired
    protected IndexingWorker worker;

    @Autowired
    protected IndexingExecutionService executionService;

    @Autowired
    protected ElasticsearchClient client;

    @Autowired
    private ElasticsearchContainer container;

    @Autowired
    private ElasticsearchConnectionDetails connection;

    /** 임베딩 요청마다 받은 입력. */
    protected final List<List<String>> batches = new CopyOnWriteArrayList<>();

    @BeforeEach
    void resetWorkerState() throws IOException {
        // 인덱스를 지우므로 테스트 컨테이너에 연결됐을 때만 진행한다
        assertThat(connection.getNodes()).singleElement()
                .satisfies(node -> assertThat(node.port()).isEqualTo(container.getMappedPort(9200)));
        client.indices().delete(d -> d.index(INDEX).ignoreUnavailable(true));
        jdbc.update("delete from index_cleanups");
        jdbc.update("delete from indexing_jobs");
        batches.clear();
        when(embeddingPort.modelProfile()).thenReturn(PROFILE);
        when(embeddingPort.fetchModelProfile()).thenReturn(PROFILE);
        doAnswer(invocation -> vectorsFor(invocation.getArgument(0))).when(embeddingPort).embed(anyList());
    }

    /** 요청을 기록하고 입력마다 결정적인 1024차원 단위 벡터를 돌려준다. */
    protected List<float[]> vectorsFor(List<String> inputs) {
        batches.add(List.copyOf(inputs));
        return inputs.stream().map(IndexingWorkerTestSupport::vectorOf).toList();
    }

    protected static float[] vectorOf(String input) {
        Random random = new Random(input.hashCode());
        float[] vector = new float[1024];
        double sum = 0;
        for (int i = 0; i < vector.length; i++) {
            vector[i] = (float) random.nextGaussian();
            sum += vector[i] * vector[i];
        }
        float norm = (float) Math.sqrt(sum);
        for (int i = 0; i < vector.length; i++) {
            vector[i] /= norm;
        }
        return vector;
    }

    protected List<Integer> batchSizes() {
        return batches.stream().map(List::size).toList();
    }

    protected static String chunk(String key, String parentKey, String type, String title, String content) {
        return chunk(key, parentKey, type, title, content, null, null, "");
    }

    protected static String chunk(String key, String parentKey, String type, String title, String content,
            String clauseNo, String effectiveFrom, String sources) {
        return """
                {"key":"%s","id":null,"parentKey":%s,"type":"%s","title":"%s","content":"%s","clauseNo":%s,\
                "effectiveFrom":%s,"sources":[%s]}"""
                .formatted(key, quoted(parentKey), type, title, content, quoted(clauseNo), quoted(effectiveFrom),
                        sources);
    }

    private static String quoted(String value) {
        return value == null ? "null" : '"' + value + '"';
    }

    /** 최상위 {@code CONTENT} 청크를 본문 순서대로 만든다. 제목은 {@code 조항 1}부터다. */
    protected static String[] contents(String... contents) {
        String[] nodes = new String[contents.length];
        for (int i = 0; i < contents.length; i++) {
            nodes[i] = chunk("k" + i, null, "CONTENT", "조항 " + (i + 1), contents[i]);
        }
        return nodes;
    }

    /** 앞의 것일수록 긴, 길이가 모두 다른 본문. */
    protected static String[] descending(int count) {
        String[] contents = new String[count];
        for (int i = 0; i < count; i++) {
            contents[i] = SECRET + " " + "규정 ".repeat(count - i);
        }
        return contents;
    }

    protected long postWith(long boardId, String... nodes) throws Exception {
        long postId = createPostIn(boardId);
        saveChunks(postId, String.join(",", nodes), "").andExpect(status().isOk());
        approve(postId).andExpect(status().isOk());
        return postId;
    }

    protected long requestPublish(long postId) throws Exception {
        return readNumber(publish(postId, UUID.randomUUID().toString()).andExpect(status().isAccepted()),
                "$.data.jobId");
    }

    /** 발행을 요청하고 Worker를 한 번 돌린다. */
    protected long publishAndRun(long postId) throws Exception {
        long jobId = requestPublish(postId);
        worker.runPending();
        return jobId;
    }

    /** 색인까지 끝난 발행 글. */
    protected long publishedPost(long boardId) throws Exception {
        long postId = postWith(boardId, contents("기존 연차 휴가 규정", "기존 경조사 휴가 규정"));
        long jobId = publishAndRun(postId);
        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS");
        batches.clear();
        return postId;
    }

    protected long chunkId(long postId, String title) {
        return jdbc.queryForObject("select chunk_id from post_chunks where post_id = ? and title = ?", Long.class,
                postId, title);
    }

    protected Long activePostId(long boardId) {
        return jdbc.queryForObject("select active_post_id from boards where board_id = ?", Long.class, boardId);
    }

    protected String postStatus(long postId) {
        return jdbc.queryForObject("select status from posts where post_id = ?", String.class, postId);
    }

    protected int countCleanups(long postId) {
        return jdbc.queryForObject("select count(*) from index_cleanups where post_id = ?", Integer.class, postId);
    }

    /** 정리 기록의 {@code due_at}까지 남은 초. */
    protected double secondsUntilDue(long postId) {
        return jdbc.queryForObject("select extract(epoch from due_at - now()) from index_cleanups where post_id = ?",
                Double.class, postId);
    }

    protected void insertCleanup(long boardId, long postId, int secondsFromNow) {
        jdbc.update("insert into index_cleanups (post_id, board_id, due_at, created_at, updated_at) "
                + "values (?, ?, now() + ? * interval '1 second', now(), now())", postId, boardId, secondsFromNow);
    }

    protected void makeCleanupsDue() {
        jdbc.update("update index_cleanups set due_at = now() - interval '1 second'");
    }

    protected void expireLease(long jobId) {
        jdbc.update("update indexing_jobs set lease_until = now() - interval '1 second' where job_id = ?", jobId);
    }

    /** ES에 있는 글의 문서를 {@code _id}별로 읽는다. spy를 거치지 않는다. */
    protected Map<String, Map<?, ?>> documents(long postId) {
        try {
            if (!client.indices().exists(e -> e.index(INDEX)).value()) {
                return Map.of();
            }
            client.indices().refresh(r -> r.index(INDEX));
            return client.search(s -> s.index(INDEX)
                            .query(q -> q.term(t -> t.field("postId").value(String.valueOf(postId))))
                            .source(src -> src.filter(f -> f.excludeVectors(false)))
                            .size(100), Map.class)
                    .hits().hits().stream()
                    .collect(Collectors.toMap(hit -> hit.id(), hit -> (Map<?, ?>) hit.source()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    protected Set<String> documentIds(long postId) {
        return documents(postId).keySet();
    }

    /** 글의 본문 있는 청크 전부의 문서 {@code _id}. */
    protected Set<String> expectedDocumentIds(long postId) {
        return new HashSet<>(jdbc.queryForList(
                "select post_id || ':' || chunk_id from post_chunks where post_id = ? and content <> ''",
                String.class, postId));
    }

    protected boolean indexExists() throws IOException {
        return client.indices().exists(e -> e.index(INDEX)).value();
    }

    /** 실패 원인이 있고, 본문이 섞이지 않았고, 컬럼 길이 안이다. */
    protected String assertFailed(long jobId) {
        Map<String, Object> row = jobRow(jobId);
        assertThat(row).containsEntry("state", "FAILED");
        String error = (String) row.get("error");
        assertThat(error).isNotBlank().doesNotContain(SECRET);
        assertThat(error.length()).isLessThanOrEqualTo(500);
        return error;
    }

    /** 활성 글 id, 발행 상태, ES 문서가 모두 그대로다. */
    protected void assertOldKept(long boardId, long oldPostId) {
        assertThat(activePostId(boardId)).isEqualTo(oldPostId);
        assertThat(postStatus(oldPostId)).isEqualTo("PUBLISHED");
        assertThat(documentIds(oldPostId)).hasSize(2).isEqualTo(expectedDocumentIds(oldPostId));
    }
}
