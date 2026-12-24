package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 색인 작업 테스트의 공통 준비. 아직 API로 만들 수 없는 상태(발행, 과거 글, 작업의 진행·실패)는 JDBC로 직접 정한다.
 */
abstract class IndexingTestSupport extends ApiTest {

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    protected long createPostIn(long boardId) throws Exception {
        return readNumber(postJson("{\"title\":\"2026년 복지규정\"}", "/api/boards/{id}/posts", boardId), "$.data.id");
    }

    /** 본문 있는 청크 하나를 가진 승인한 글. */
    protected long approvedPost(long boardId) throws Exception {
        long postId = createPostIn(boardId);
        saveChunks(postId, node("a", null, null, "CONTENT", "본문", ""), "").andExpect(status().isOk());
        approve(postId).andExpect(status().isOk());
        return postId;
    }

    protected ResultActions publish(long postId, String key) throws Exception {
        return mvc.perform(post("/api/posts/{id}/publish", postId).header("Idempotency-Key", key));
    }

    protected ResultActions retry(long jobId) throws Exception {
        return mvc.perform(post("/api/jobs/{id}/retry", jobId));
    }

    protected void setPostStatus(long postId, String postStatus) {
        jdbc.update("update posts set status = ? where post_id = ?", postStatus, postId);
    }

    /** 진행 중인 상태는 lease를 멀리 두어 다른 Worker가 가져가지 않게 한다. */
    protected long insertJob(long boardId, long postId, String key, String state) {
        return insertJob(jdbc, boardId, postId, key, state);
    }

    protected static long insertJob(JdbcTemplate template, long boardId, long postId, String key, String state) {
        boolean running = state.equals("RUNNING") || state.equals("VERIFYING");
        return template.queryForObject("""
                insert into indexing_jobs (board_id, post_id, idempotency_key, state, attempt, owner, lease_until,
                        fence, model_profile, total, processed, error, created_at, updated_at)
                values (?, ?, ?, ?, 1, ?, case when ? then now() + interval '1 day' end,
                        3, 'bge-m3@sha256:fixed', 5, 2, ?, now(), now())
                returning job_id""", Long.class, boardId, postId, key, state, running ? "test-worker" : null, running,
                state.equals("FAILED") ? "색인에 실패했습니다." : null);
    }

    protected void setJobState(long jobId, String state) {
        jdbc.update("update indexing_jobs set state = ? where job_id = ?", state, jobId);
    }

    protected Map<String, Object> jobRow(long jobId) {
        return jdbc.queryForMap("select * from indexing_jobs where job_id = ?", jobId);
    }

    protected int countJobs(long boardId) {
        return jdbc.queryForObject("select count(*) from indexing_jobs where board_id = ?", Integer.class, boardId);
    }

    protected int countActiveJobs(long boardId) {
        return jdbc.queryForObject("select count(*) from indexing_jobs where board_id = ? "
                + "and state in ('QUEUED', 'RUNNING', 'VERIFYING')", Integer.class, boardId);
    }

    /**
     * 게시판 행을 잠근 채 요청을 보낸다. 요청이 잠금을 기다리는 것을 확인한 뒤 같은 트랜잭션에서 {@code change}를 실행하고
     * 커밋한다. 요청이 잠금 뒤의 값을 읽는지 시간에 기대지 않고 확인한다.
     */
    protected ResultActions whileBoardLocked(long boardId, Callable<ResultActions> request,
            Consumer<JdbcTemplate> change) throws Exception {
        try (ExecutorService executor = Executors.newSingleThreadExecutor();
                Connection connection = dataSource.getConnection()) {
            JdbcTemplate locked = lockBoard(connection, boardId);
            try {
                Future<ResultActions> response = executor.submit(request);
                await().atMost(Duration.ofSeconds(10)).until(() -> response.isDone() || lockWaiters() > 0);
                assertThat(response.isDone()).as("요청은 게시판 행 잠금을 기다려야 한다").isFalse();
                change.accept(locked);
                connection.commit();
                return response.get(10, TimeUnit.SECONDS);
            } finally {
                connection.rollback();
            }
        }
    }

    /** 게시판 행을 잠근 동안 요청을 모두 보낸 뒤 풀어 겹쳐 실행한다. 각 요청의 결과를 보낸 순서로 반환한다. */
    protected List<ResultActions> concurrently(long boardId, List<Callable<ResultActions>> requests) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(requests.size());
                Connection connection = dataSource.getConnection()) {
            lockBoard(connection, boardId);
            List<Future<ResultActions>> responses = new ArrayList<>();
            try {
                requests.forEach(request -> responses.add(executor.submit(request)));
                await().atMost(Duration.ofSeconds(10)).until(() -> lockWaiters() >= requests.size()
                        || responses.stream().anyMatch(Future::isDone));
            } finally {
                connection.rollback();
            }
            List<ResultActions> results = new ArrayList<>();
            for (Future<ResultActions> response : responses) {
                results.add(response.get(10, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    protected static int statusOf(ResultActions result) {
        return result.andReturn().getResponse().getStatus();
    }

    private static JdbcTemplate lockBoard(Connection connection, long boardId) throws SQLException {
        connection.setAutoCommit(false);
        JdbcTemplate locked = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        locked.queryForList("select board_id from boards where board_id = ? for update", boardId);
        return locked;
    }

    private int lockWaiters() {
        return jdbc.queryForObject("select count(*) from pg_stat_activity "
                + "where datname = current_database() and wait_event_type = 'Lock'", Integer.class);
    }
}
