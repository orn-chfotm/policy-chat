package com.easypolicy.indexing;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.service.PostFileStorage;
import java.io.ByteArrayInputStream;
import java.sql.Connection;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 게시글 삭제 테스트의 공통 준비. 파일은 저장소에 실제로 만들고 DB 행은 JDBC로 직접 넣는다. 기대값은 구현 코드가 아니라
 * 테스트에서 정한 값과 DB 행 수로 계산한다.
 */
abstract class PostDeleteTestSupport extends IndexingWorkerTestSupport {

    /** 글에 딸린 행을 세는 표. 모두 {@code post_id} 컬럼이 있다. */
    private static final List<String> POST_TABLES = List.of("posts", "post_chunks", "post_chunk_sources",
            "chunk_relations", "post_files", "parse_jobs", "indexing_jobs", "index_cleanups");

    @Autowired
    protected PostFileStorage postFileStorage;

    @Autowired
    protected DataSource deleteDataSource;

    protected ResultActions deletePost(long postId) throws Exception {
        return deletePath("/api/posts/{id}", postId);
    }

    /** 저장소에 실제 파일을 만들고 글에 등록한다. 파일 id를 반환한다. */
    protected long attachFile(long postId) {
        StoredFile stored = postFileStorage.store(new ByteArrayInputStream("%PDF-test".getBytes()), "a.pdf",
                "application/pdf");
        return jdbc.queryForObject("insert into post_files (post_id, storage_key, original_name, mime, sha256, "
                + "page_count, created_at, updated_at) values (?, ?, 'a.pdf', 'application/pdf', ?, 2, now(), now()) "
                + "returning file_id", Long.class, postId, stored.storageKey(), stored.sha256());
    }

    protected String storageKeyOf(long fileId) {
        return jdbc.queryForObject("select storage_key from post_files where file_id = ?", String.class, fileId);
    }

    protected void insertParseJob(long postId, long fileId, String state) {
        jdbc.update("insert into parse_jobs (post_id, file_id, state, attempt, created_at, updated_at) "
                + "values (?, ?, ?, 1, now(), now())", postId, fileId, state);
    }

    /**
     * 파일, 청크 3개(그룹, 출처가 있는 본문, 공통 규칙), 연관, 끝난 추출 Job을 가진 글. 승인하지 않으면 {@code DRAFT}다.
     */
    protected long richPost(long boardId, boolean approved) throws Exception {
        long postId = createPostIn(boardId);
        long fileId = attachFile(postId);
        String source = "{\"fileId\":%d,\"pageStart\":1,\"pageEnd\":2}".formatted(fileId);
        saveChunks(postId, node("g", null, null, "GROUP", "", "") + ","
                + node("a", null, "g", "CONTENT", "연차", source) + ","
                + node("c", null, "g", "COMMON_RULE", "공통 절차", ""), relation("a", "c", "COMMON"))
                .andExpect(status().isOk());
        insertParseJob(postId, fileId, "SUCCEEDED");
        if (approved) {
            approve(postId).andExpect(status().isOk());
        }
        return postId;
    }

    /** 글에 딸린 표별 행 수. 삭제 전후를 비교한다. */
    protected Map<String, Integer> rowsOf(long postId) {
        Map<String, Integer> rows = new LinkedHashMap<>();
        for (String table : POST_TABLES) {
            rows.put(table, jdbc.queryForObject("select count(*) from " + table + " where post_id = ?",
                    Integer.class, postId));
        }
        return rows;
    }

    /** 색인 Job이 없던 글의 삭제 뒤 기대값. 정리 기록도 0건이다. */
    protected static Map<String, Integer> noRows() {
        return noRowsWithCleanups(0);
    }

    /**
     * 삭제 뒤 기대값. 글에 딸린 행은 모두 0건이고, 정리 기록은 남기는 것이 계약(D-32)이므로 지정한 건수다.
     * 색인 Job이 있던 글은 1건, 없던 글은 0건이다.
     */
    protected static Map<String, Integer> noRowsWithCleanups(int cleanups) {
        Map<String, Integer> rows = new LinkedHashMap<>();
        POST_TABLES.forEach(table -> rows.put(table, 0));
        rows.put("index_cleanups", cleanups);
        return rows;
    }

    /**
     * 글 행을 잠근 채 두 요청을 차례로 보내 잠금 대기열에 세운 뒤 푼다. 먼저 보낸 요청이 먼저 잠금을 얻는다. 두 요청은
     * 반드시 글 행 잠금을 기다려야 한다. 결과를 보낸 순서로 반환한다.
     */
    protected List<ResultActions> queuedOnPost(long postId, Callable<ResultActions> first,
            Callable<ResultActions> second) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(2);
                Connection connection = deleteDataSource.getConnection()) {
            connection.setAutoCommit(false);
            new JdbcTemplate(new SingleConnectionDataSource(connection, true))
                    .queryForList("select post_id from posts where post_id = ? for update", postId);
            try {
                Future<ResultActions> a = executor.submit(first);
                await().atMost(Duration.ofSeconds(10)).until(() -> a.isDone() || lockWaiters() >= 1);
                Future<ResultActions> b = executor.submit(second);
                await().atMost(Duration.ofSeconds(10)).until(() -> b.isDone() || lockWaiters() >= 2);
                connection.rollback();
                return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
            } finally {
                connection.rollback();
            }
        }
    }

    protected int lockWaiters() {
        return jdbc.queryForObject("select count(*) from pg_stat_activity "
                + "where datname = current_database() and wait_event_type = 'Lock'", Integer.class);
    }
}
