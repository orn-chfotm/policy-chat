package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;

import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.search.port.SearchException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** 이전 글과 실패한 글의 ES 문서 정리(B6, C8). */
class IndexingWorkerCleanupTest extends IndexingWorkerTestSupport {

    static List<RuntimeException> cleanupFailures() {
        return List.of(new SearchException(SearchException.Reason.UNAVAILABLE, "연결 실패"),
                new SearchException(SearchException.Reason.REJECTED, "거절"),
                new IllegalStateException("예상하지 못한 오류"));
    }

    @ParameterizedTest
    @MethodSource("cleanupFailures")
    void keepsPublicationAndRetriesCleanupLater(RuntimeException failure) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents("새 연차 휴가 규정"));
        long jobId = publishAndRun(next);
        makeCleanupsDue();
        doThrow(failure).when(searchPort).deletePost(any(), any());

        worker.runPending();

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS");
        assertThat(activePostId(boardId)).isEqualTo(next);
        assertThat(documentIds(old)).hasSize(2);
        assertThat(secondsUntilDue(old)).isBetween(240.0, 301.0);

        doCallRealMethod().when(searchPort).deletePost(any(), any());
        makeCleanupsDue();
        worker.runPending();

        assertThat(documentIds(old)).isEmpty();
        assertThat(countCleanups(old)).isZero();
    }

    @Test
    void onlyRemovesRecordOfActivePost() throws Exception {
        long boardId = createBoard();
        long active = publishedPost(boardId);
        insertCleanup(boardId, active, -1);

        worker.runPending();

        assertThat(countCleanups(active)).isZero();
        assertOldKept(boardId, active);
    }

    @Test
    void skipsPostWhoseJobIsInProgress() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        publishAndRun(postWith(boardId, contents("새 연차 휴가 규정")));
        makeCleanupsDue();
        double due = secondsUntilDue(old);
        insertJob(boardId, old, "republish", "RUNNING");

        worker.runPending();

        assertThat(countCleanups(old)).isEqualTo(1);
        assertThat(secondsUntilDue(old)).isLessThan(due + 1);
        assertThat(documentIds(old)).hasSize(2);
    }

    @Test
    void continuesAfterOneCleanupFails() throws Exception {
        long firstBoard = createBoard();
        long first = publishedPost(firstBoard);
        publishAndRun(postWith(firstBoard, contents("새 연차 휴가 규정")));
        long secondBoard = createBoard();
        long second = publishedPost(secondBoard);
        publishAndRun(postWith(secondBoard, contents("새 출장 여비 규정")));
        jdbc.update("update index_cleanups set due_at = now() - interval '2 seconds' where post_id = ?", first);
        jdbc.update("update index_cleanups set due_at = now() - interval '1 second' where post_id = ?", second);
        doThrow(new SearchException(SearchException.Reason.REJECTED, "거절"))
                .when(searchPort).deletePost(any(), eq(first));

        worker.runPending();

        assertThat(countCleanups(first)).isEqualTo(1);
        assertThat(documentIds(first)).hasSize(2);
        assertThat(countCleanups(second)).isZero();
        assertThat(documentIds(second)).isEmpty();
    }

    @Test
    void processesPendingJobsBeforeCleanups() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        publishAndRun(postWith(boardId, contents("새 연차 휴가 규정")));
        makeCleanupsDue();
        requestPublish(postWith(createBoard(), contents("출장 여비 규정")));
        List<Integer> cleanupsDuringIndexing = new ArrayList<>();
        doAnswer(invocation -> {
            cleanupsDuringIndexing.add(countCleanups(old));
            return vectorsFor(invocation.getArgument(0));
        }).when(embeddingPort).embed(anyList());

        worker.runPending();

        assertThat(cleanupsDuringIndexing).containsExactly(1);
        assertThat(countCleanups(old)).isZero();
        assertThat(documentIds(old)).isEmpty();
    }

    @Test
    void removesPartialDocumentsOfFailedPostOnly() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(descending(6)));
        List<Integer> partial = new ArrayList<>();
        doAnswer(invocation -> vectorsFor(invocation.getArgument(0))).doAnswer(invocation -> {
            partial.add(documentIds(next).size());
            throw new EmbeddingException(EmbeddingException.Reason.INVALID, "거절");
        }).when(embeddingPort).embed(anyList());

        long jobId = publishAndRun(next);

        assertFailed(jobId);
        assertThat(partial).containsExactly(4);
        assertThat(documentIds(next)).isEmpty();
        assertThat(countCleanups(next)).isZero();
        assertOldKept(boardId, old);
    }

    @Test
    void makesExistingRecordOfFailedPostDueNow() throws Exception {
        long boardId = createBoard();
        long postId = postWith(boardId, contents(SECRET));
        insertCleanup(boardId, postId, 86_400);
        doThrow(new EmbeddingException(EmbeddingException.Reason.INVALID, "거절"))
                .when(embeddingPort).embed(anyList());

        long jobId = publishAndRun(postId);

        assertFailed(jobId);
        assertThat(countCleanups(postId)).isZero();
    }
}
