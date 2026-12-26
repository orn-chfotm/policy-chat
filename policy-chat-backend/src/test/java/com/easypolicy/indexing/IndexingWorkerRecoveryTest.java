package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.indexing.dto.ClaimedJob;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** claim, heartbeat, 전환 트랜잭션, 재시작과 소유권(C5~C7). */
class IndexingWorkerRecoveryTest extends IndexingWorkerTestSupport {

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void claimsQueuedJobWithNewFenceAndLease() throws Exception {
        long boardId = createBoard();
        long postId = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(postId);
        jdbc.update("update indexing_jobs set processed = 1 where job_id = ?", jobId);

        ClaimedJob job = executionService.claim("worker-1").orElseThrow();

        assertThat(job).isEqualTo(new ClaimedJob(jobId, boardId, postId, "worker-1", 1L, PROFILE));
        assertThat(jobRow(jobId)).containsEntry("state", "RUNNING").containsEntry("attempt", 1)
                .containsEntry("fence", 1L).containsEntry("owner", "worker-1").containsEntry("processed", 0);
        assertThat(leaseSeconds(jobId)).isBetween(100.0, 121.0);
        assertThat(executionService.claim("worker-2")).isEmpty();
    }

    @Test
    void concurrentClaimsNeverTakeTheSameJob() throws Exception {
        long first = requestPublish(postWith(createBoard(), contents(SECRET)));
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<ClaimedJob> held = executor.submit(() -> transaction.execute(tx -> {
                try {
                    ClaimedJob job = executionService.claim("worker-1").orElseThrow();
                    claimed.countDown();
                    release.await(30, TimeUnit.SECONDS);
                    return job;
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                } finally {
                    claimed.countDown();
                }
            }));
            try {
                assertThat(claimed.await(10, TimeUnit.SECONDS)).isTrue();
                // 커밋 전의 작업은 기다리지 않고 건너뛴다
                assertThat(executor.submit(() -> executionService.claim("worker-2")).get(5, TimeUnit.SECONDS))
                        .isEmpty();
                long second = requestPublish(postWith(createBoard(), contents(SECRET)));
                assertThat(executor.submit(() -> executionService.claim("worker-2")).get(5, TimeUnit.SECONDS))
                        .get().extracting(ClaimedJob::jobId).isEqualTo(second);
            } finally {
                release.countDown();
            }
            assertThat(held.get(10, TimeUnit.SECONDS).jobId()).isEqualTo(first);
        }
    }

    @ParameterizedTest
    @CsvSource({"RUNNING,1", "VERIFYING,1", "RUNNING,3"})
    void finishesJobWhoseLeaseExpired(String state, int attempt) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents("새 연차 휴가 규정"));
        long jobId = requestPublish(next);
        abandon(jobId, state, attempt);

        worker.runPending();

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS").containsEntry("attempt", attempt + 1)
                .containsEntry("fence", 8L).containsEntry("processed", 1);
        assertThat(activePostId(boardId)).isEqualTo(next);
        assertThat(postStatus(old)).isEqualTo("ARCHIVED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"RUNNING", "VERIFYING"})
    void leavesJobWithLiveLease(String state) throws Exception {
        long jobId = requestPublish(postWith(createBoard(), contents(SECRET)));
        abandon(jobId, state, 1);
        jdbc.update("update indexing_jobs set lease_until = now() + interval '1 minute' where job_id = ?", jobId);

        worker.runPending();

        assertThat(jobRow(jobId)).containsEntry("state", state).containsEntry("attempt", 1)
                .containsEntry("fence", 7L).containsEntry("owner", "dead-worker");
        verify(embeddingPort, never()).embed(anyList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"RUNNING", "VERIFYING"})
    void failsJobAfterFourRuns(String state) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        // 준비에서 기존 글을 색인한 호출은 뺀다
        clearInvocations(embeddingPort);
        long next = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(next);
        abandon(jobId, state, 4);
        searchPort.index(List.of(new ChunkDocument(boardId, next, chunkId(next, "조항 1"), null, "CONTENT",
                List.of(), "조항 1", SECRET, "복지규정", null, List.of(), List.of(), List.of(), null, null, null)));

        worker.runPending();

        assertFailed(jobId);
        assertThat(jobRow(jobId)).containsEntry("attempt", 4);
        verify(embeddingPort, never()).embed(anyList());
        assertThat(documentIds(next)).isEmpty();
        assertOldKept(boardId, old);
    }

    @ParameterizedTest
    @ValueSource(strings = {"embed", "index"})
    void leavesJobUntouchedWhenInterrupted(String point) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(next);
        if (point.equals("embed")) {
            doAnswer(invocation -> {
                batches.add(invocation.getArgument(0));
                Thread.currentThread().interrupt();
                throw new EmbeddingException(EmbeddingException.Reason.UNAVAILABLE, "중단");
            }).when(embeddingPort).embed(anyList());
        } else {
            doAnswer(invocation -> {
                Thread.currentThread().interrupt();
                throw new SearchException(SearchException.Reason.UNAVAILABLE, "중단");
            }).when(searchPort).index(anyList());
        }

        Thread thread = new Thread(worker::runPending);
        thread.start();
        thread.join(30_000);

        assertThat(thread.isAlive()).isFalse();
        assertThat(batches).hasSize(1);
        assertThat(jobRow(jobId)).containsEntry("state", "RUNNING").containsEntry("error", null)
                .containsEntry("attempt", 1);
        assertThat(countCleanups(next)).isZero();
        assertOldKept(boardId, old);

        doAnswer(invocation -> vectorsFor(invocation.getArgument(0))).when(embeddingPort).embed(anyList());
        doCallRealMethod().when(searchPort).index(anyList());
        expireLease(jobId);
        worker.runPending();

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS").containsEntry("attempt", 2);
        assertThat(activePostId(boardId)).isEqualTo(next);
    }

    @Test
    void heartbeatExtendsLeaseWhileEmbedding() throws Exception {
        long jobId = requestPublish(postWith(createBoard(), contents(SECRET)));
        whileEmbedding(() -> {
            jdbc.update("update indexing_jobs set lease_until = now() + interval '1 second' where job_id = ?", jobId);

            worker.heartbeat();

            assertThat(leaseSeconds(jobId)).isGreaterThan(100.0);
            assertThat(jobRow(jobId)).containsEntry("state", "RUNNING");
        });
        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS");
    }

    @Test
    void stopsQuietlyWhenHeartbeatFindsOwnershipLost() throws Exception {
        long boardId = createBoard();
        long postId = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(postId);
        whileEmbedding(() -> {
            jdbc.update("update indexing_jobs set fence = fence + 1, owner = 'other' where job_id = ?", jobId);
            jdbc.update("update indexing_jobs set lease_until = now() + interval '10 seconds' where job_id = ?",
                    jobId);

            worker.heartbeat();

            assertThat(leaseSeconds(jobId)).isLessThanOrEqualTo(10.0);
        });

        verify(searchPort, never()).index(anyList());
        assertThat(jobRow(jobId)).containsEntry("state", "RUNNING").containsEntry("owner", "other")
                .containsEntry("error", null);
        assertThat(countCleanups(postId)).isZero();
        assertThat(activePostId(boardId)).isNull();
    }

    @Test
    void stopsQuietlyWhenAnotherWorkerTookTheJob() throws Exception {
        long boardId = createBoard();
        long postId = postWith(boardId, contents(descending(6)));
        long jobId = requestPublish(postId);
        doAnswer(invocation -> {
            jdbc.update("update indexing_jobs set fence = fence + 1, owner = 'other' where job_id = ?", jobId);
            return vectorsFor(invocation.getArgument(0));
        }).when(embeddingPort).embed(anyList());

        worker.runPending();

        assertThat(batches).hasSize(1);
        assertThat(jobRow(jobId)).containsEntry("state", "RUNNING").containsEntry("processed", 0)
                .containsEntry("error", null);
        assertThat(countCleanups(postId)).isZero();
        assertThat(activePostId(boardId)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"worker-1", "worker-2"})
    void rejectsEveryReportWithOldFence(String newOwner) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents("새 연차 휴가 규정"));
        long jobId = requestPublish(next);
        ClaimedJob stale = executionService.claim("worker-1").orElseThrow();
        expireLease(jobId);
        ClaimedJob current = executionService.claim(newOwner).orElseThrow();
        assertThat(current.fence()).isEqualTo(stale.fence() + 1);
        List<Object> before = snapshot(boardId);

        assertThat(executionService.heartbeat(stale)).isFalse();
        assertThat(executionService.saveProgress(stale, 1)).isFalse();
        assertThat(executionService.startVerifying(stale)).isFalse();
        assertThat(executionService.complete(stale)).isFalse();
        assertThat(executionService.fail(stale, "늦은 실패")).isFalse();

        assertThat(snapshot(boardId)).isEqualTo(before);
        assertThat(activePostId(boardId)).isEqualTo(old);
    }

    @Test
    void acceptsCurrentOwnerAndRejectsReportsAfterSuccess() throws Exception {
        long boardId = createBoard();
        long next = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(next);
        ClaimedJob job = executionService.claim("worker-1").orElseThrow();

        assertThat(executionService.heartbeat(job)).isTrue();
        assertThat(executionService.saveProgress(job, 1)).isTrue();
        assertThat(executionService.startVerifying(job)).isTrue();
        assertThat(executionService.heartbeat(job)).isTrue();
        assertThat(jobRow(jobId)).containsEntry("state", "VERIFYING").containsEntry("processed", 1);
        assertThat(executionService.complete(job)).isTrue();
        List<Object> published = snapshot(boardId);

        // 전환 커밋의 응답만 끊겨 실패를 기록하려 해도 성공한 작업을 덮지 않는다
        assertThat(executionService.fail(job, "응답 끊김")).isFalse();
        assertThat(executionService.heartbeat(job)).isFalse();
        assertThat(executionService.complete(job)).isFalse();
        assertThat(snapshot(boardId)).isEqualTo(published);
    }

    @Test
    void recordsFailureAndImmediateCleanupTogether() throws Exception {
        long boardId = createBoard();
        long postId = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(postId);
        ClaimedJob job = executionService.claim("worker-1").orElseThrow();

        assertThat(executionService.fail(job, "실패 원인")).isTrue();

        assertThat(jobRow(jobId)).containsEntry("state", "FAILED").containsEntry("error", "실패 원인");
        assertThat(secondsUntilDue(postId)).isLessThanOrEqualTo(0.5);
    }

    @Test
    void rollsBackWholeTransitionWhenItFails() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(next);
        ClaimedJob job = executionService.claim("worker-1").orElseThrow();
        assertThat(executionService.startVerifying(job)).isTrue();
        List<Object> before = snapshot(boardId);

        withBrokenTransition(() -> {
            assertThatThrownBy(() -> executionService.complete(job))
                    .isNotInstanceOf(UnsupportedOperationException.class);
            assertThat(snapshot(boardId)).isEqualTo(before);

            expireLease(jobId);
            worker.runPending();
        });

        assertFailed(jobId);
        assertOldKept(boardId, old);
        assertThat(postStatus(next)).isEqualTo("APPROVED");
        assertThat(countCleanups(old)).isZero();
    }

    @Test
    void transitionKeepsBoardStatusChangedByAnotherTransaction() throws Exception {
        long boardId = createBoard();
        long next = postWith(boardId, contents(SECRET));
        requestPublish(next);
        ClaimedJob job = executionService.claim("worker-1").orElseThrow();
        assertThat(executionService.startVerifying(job)).isTrue();

        whileBoardLocked(boardId, () -> {
            assertThat(executionService.complete(job)).isTrue();
            return null;
        }, locked -> locked.update("update boards set status = 'INACTIVE' where board_id = ?", boardId));

        assertThat(jdbc.queryForMap("select * from boards where board_id = ?", boardId))
                .containsEntry("status", "INACTIVE").containsEntry("active_post_id", next);
    }

    @Test
    void transitionChecksOwnershipAfterLockingBoard() throws Exception {
        long boardId = createBoard();
        long next = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(next);
        ClaimedJob job = executionService.claim("worker-1").orElseThrow();
        assertThat(executionService.startVerifying(job)).isTrue();

        whileBoardLocked(boardId, () -> {
            assertThat(executionService.complete(job)).isFalse();
            return null;
        }, locked -> locked.update("update indexing_jobs set fence = fence + 1 where job_id = ?", jobId));

        assertThat(activePostId(boardId)).isNull();
        assertThat(postStatus(next)).isEqualTo("APPROVED");
        assertThat(jobRow(jobId)).containsEntry("state", "VERIFYING");
    }

    /** 서버가 처리 중에 꺼진 작업. fence는 7이고 lease는 지났다. */
    private void abandon(long jobId, String state, int attempt) {
        jdbc.update("update indexing_jobs set state = ?, attempt = ?, owner = 'dead-worker', fence = 7, "
                + "lease_until = now() - interval '1 second' where job_id = ?", state, attempt, jobId);
    }

    private double leaseSeconds(long jobId) {
        return jdbc.queryForObject("select extract(epoch from lease_until - now()) from indexing_jobs "
                + "where job_id = ?", Double.class, jobId);
    }

    /** 게시판, 게시글, 작업, 정리 기록의 모든 값. */
    private List<Object> snapshot(long boardId) {
        List<Map<String, Object>> board = jdbc.queryForList("select * from boards where board_id = ?", boardId);
        return List.of(board,
                jdbc.queryForList("select * from posts where board_id = ? order by post_id", boardId),
                jdbc.queryForList("select * from indexing_jobs where board_id = ? order by job_id", boardId),
                jdbc.queryForList("select * from index_cleanups where board_id = ? order by post_id", boardId));
    }

    /** 임베딩 호출 중에 {@code action}을 실행하고 Worker가 끝날 때까지 기다린다. */
    private void whileEmbedding(Runnable action) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
            entered.countDown();
            release.await(30, TimeUnit.SECONDS);
            return vectorsFor(invocation.getArgument(0));
        }).when(embeddingPort).embed(anyList());
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> run = executor.submit(worker::runPending);
            try {
                await().atMost(Duration.ofSeconds(30))
                        .until(() -> entered.getCount() == 0 || run.isDone());
                if (run.isDone()) {
                    run.get();
                }
                assertThat(entered.getCount()).isZero();
                action.run();
            } finally {
                release.countDown();
            }
            run.get(30, TimeUnit.SECONDS);
        }
    }

    /** 전환 트랜잭션의 마지막 기록(5분 뒤 정리)을 DB에서 실패시킨다. 바로 지울 기록은 통과한다. */
    private void withBrokenTransition(ThrowingRunnable action) throws Exception {
        jdbc.execute("create or replace function break_transition() returns trigger language plpgsql as $$ "
                + "begin if new.due_at > now() + interval '1 minute' then raise exception 'broken'; end if; "
                + "return new; end $$");
        jdbc.execute("create trigger break_transition before insert or update on index_cleanups "
                + "for each row execute function break_transition()");
        try {
            action.run();
        } finally {
            jdbc.execute("drop trigger break_transition on index_cleanups");
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
