package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.search.adapter.ElasticsearchSearchAdapter;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.SearchException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Stubber;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 색인이 실패해도 기존 글이 유지된다(C1~C4). */
@ExtendWith(OutputCaptureExtension.class)
class IndexingWorkerFailureTest extends IndexingWorkerTestSupport {

    @ParameterizedTest
    @EnumSource(names = {"UNAVAILABLE", "TIMEOUT"})
    void retriesTransientEmbeddingFailureThreeTimes(EmbeddingException.Reason reason) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        // 한 개짜리 입력은 TIMEOUT도 나눌 것이 없어 다시 부른다
        long next = postWith(boardId, contents(SECRET));
        doAnswer(invocation -> {
            batches.add(invocation.getArgument(0));
            throw new EmbeddingException(reason, "실패");
        }).when(embeddingPort).embed(anyList());

        long jobId = publishAndRun(next);

        assertThat(batchSizes()).containsExactly(1, 1, 1, 1);
        assertFailed(jobId);
        assertOldKept(boardId, old);
        assertThat(postStatus(next)).isEqualTo("APPROVED");
    }

    @Test
    void retriesUnavailableBatchAsAWhole() throws Exception {
        long postId = postWith(createBoard(), contents(descending(3)));
        doAnswer(invocation -> {
            batches.add(invocation.getArgument(0));
            throw new EmbeddingException(EmbeddingException.Reason.UNAVAILABLE, "실패");
        }).when(embeddingPort).embed(anyList());

        long jobId = publishAndRun(postId);

        assertThat(batchSizes()).containsExactly(3, 3, 3, 3);
        assertFailed(jobId);
    }

    @Test
    void succeedsWhenEmbeddingRecovers() throws Exception {
        long postId = postWith(createBoard(), contents(SECRET));
        EmbeddingException failure = new EmbeddingException(EmbeddingException.Reason.UNAVAILABLE, "실패");
        doThrow(failure).doThrow(failure).doThrow(failure)
                .doAnswer(invocation -> vectorsFor(invocation.getArgument(0)))
                .when(embeddingPort).embed(anyList());

        long jobId = publishAndRun(postId);

        verify(embeddingPort, times(4)).embed(anyList());
        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS");
    }

    @Test
    void doesNotRetryInvalidEmbeddingResponse() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(descending(3)));
        doAnswer(invocation -> {
            batches.add(invocation.getArgument(0));
            throw new EmbeddingException(EmbeddingException.Reason.INVALID, "거절");
        }).when(embeddingPort).embed(anyList());

        long jobId = publishAndRun(next);

        assertThat(batchSizes()).containsExactly(3);
        assertFailed(jobId);
        assertOldKept(boardId, old);
    }

    @ParameterizedTest
    @EnumSource(names = {"UNAVAILABLE", "TIMEOUT", "INVALID"})
    void limitsRetryOfModelDigestLookup(EmbeddingException.Reason reason) throws Exception {
        long postId = postWith(createBoard(), contents(SECRET));
        long jobId = requestPublish(postId);
        doThrow(new EmbeddingException(reason, "실패")).when(embeddingPort).fetchModelProfile();

        worker.runPending();

        verify(embeddingPort, times(reason == EmbeddingException.Reason.INVALID ? 1 : 4)).fetchModelProfile();
        verify(embeddingPort, never()).embed(anyList());
        assertFailed(jobId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ensureIndex", "index", "refresh", "findDocumentIds"})
    void retriesUnavailableSearchThreeTimes(String operation) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(SECRET));
        clearInvocations(searchPort);
        // 정리의 삭제가 안에서 refresh를 다시 부르므로 호출 횟수에서 뺀다
        doNothing().when(searchPort).deletePost(any(), any());
        failSearch(operation, doThrow(new SearchException(SearchException.Reason.UNAVAILABLE, "연결 실패")));

        long jobId = publishAndRun(next);

        verifySearch(operation, 4);
        assertFailed(jobId);
        assertOldKept(boardId, old);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ensureIndex", "index", "refresh", "findDocumentIds"})
    void succeedsWhenSearchRecovers(String operation) throws Exception {
        long postId = postWith(createBoard(), contents(SECRET));
        SearchException failure = new SearchException(SearchException.Reason.UNAVAILABLE, "연결 실패");
        failSearch(operation, doThrow(failure).doThrow(failure).doCallRealMethod());

        long jobId = publishAndRun(postId);

        verifySearch(operation, 3);
        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ensureIndex", "index", "refresh", "findDocumentIds"})
    void failsImmediatelyWhenSearchRejects(String operation) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(SECRET));
        clearInvocations(searchPort);
        // 정리의 삭제가 안에서 refresh를 다시 부르므로 호출 횟수에서 뺀다
        doNothing().when(searchPort).deletePost(any(), any());
        failSearch(operation, doThrow(new SearchException(SearchException.Reason.REJECTED, "거절")));

        long jobId = publishAndRun(next);

        verifySearch(operation, 1);
        assertFailed(jobId);
        assertOldKept(boardId, old);
    }

    @Test
    void failsWhenSomeBulkItemsAreRejected() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(descending(3)));
        doAnswer(invocation -> {
            List<ChunkDocument> documents = new ArrayList<>(invocation.getArgument(0));
            ChunkDocument last = documents.removeLast();
            documents.add(withEmbedding(last, new float[] {1f, 2f}));
            // 인자를 바꿔 실제 ES에 보낸다
            new ElasticsearchSearchAdapter(client).index(documents);
            return null;
        }).when(searchPort).index(anyList());

        long jobId = publishAndRun(next);

        assertFailed(jobId);
        assertOldKept(boardId, old);
        assertThat(documentIds(next)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missingId", "extraId", "embeddedCount", "keyword", "lowScore", "noVectorHit"})
    void failsWhenVerificationFails(String check) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(descending(3)));
        switch (check) {
            case "missingId", "extraId" -> doAnswer(invocation -> {
                @SuppressWarnings("unchecked")
                Set<String> ids = new HashSet<>((Set<String>) invocation.callRealMethod());
                if (check.equals("extraId")) {
                    ids.add(next + ":0");
                } else {
                    ids.remove(ids.iterator().next());
                }
                return ids;
            }).when(searchPort).findDocumentIds(next);
            case "embeddedCount" -> doReturn(2L).when(searchPort).countEmbedded(next);
            case "keyword" -> doReturn(0L).when(searchPort).countByContent(eq(next),
                    anyString());
            case "lowScore" -> doReturn(OptionalDouble.of(0.98)).when(searchPort).findTopVectorScore(
                    eq(next), any());
            default -> doReturn(OptionalDouble.empty()).when(searchPort).findTopVectorScore(
                    eq(next), any());
        }

        long jobId = publishAndRun(next);

        assertFailed(jobId);
        assertOldKept(boardId, old);
        assertThat(postStatus(next)).isEqualTo("APPROVED");
    }

    @Test
    void searchesWithLongestChunkAndSmallestIdOnTie() throws Exception {
        String head = "연차 휴가 규정 ".repeat(20);
        long postId = postWith(createBoard(), contents("짧은 규정", head + "갑갑갑", head + "을을을"));
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<float[]> vector = ArgumentCaptor.forClass(float[].class);

        publishAndRun(postId);

        verify(searchPort).countByContent(eq(postId), text.capture());
        verify(searchPort).findTopVectorScore(eq(postId), vector.capture());
        assertThat(text.getValue()).isEqualTo((head + "갑갑갑").substring(0, 100));
        assertThat(vector.getValue()).isEqualTo(vectorOf("게시판: 복지규정\n제목: 조항 2\n본문: " + head + "갑갑갑"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"setting", "digest", "index", "job"})
    void failsOnModelProfileMismatch(String source) throws Exception {
        long boardId = createBoard();
        long postId = postWith(boardId, contents(SECRET));
        long jobId = requestPublish(postId);
        switch (source) {
            case "setting" -> when(embeddingPort.modelProfile()).thenReturn("other");
            case "digest" -> when(embeddingPort.fetchModelProfile()).thenReturn("other");
            case "index" -> searchPort.ensureIndex("other");
            default -> jdbc.update("update indexing_jobs set model_profile = 'other' where job_id = ?", jobId);
        }

        worker.runPending();

        assertFailed(jobId);
        verify(embeddingPort, never()).embed(anyList());
        assertThat(indexExists()).isEqualTo(source.equals("index"));
        assertThat(activePostId(boardId)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"runtime", "error"})
    void failsUnexpectedErrorAndContinuesWithNextJob(String kind, CapturedOutput output) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long failing = postWith(boardId, contents(SECRET));
        long otherBoard = createBoard();
        long other = postWith(otherBoard, contents("출장 여비 규정"));
        long failingJob = requestPublish(failing);
        long otherJob = requestPublish(other);
        doAnswer(invocation -> {
            List<String> inputs = invocation.getArgument(0);
            if (inputs.getFirst().contains(SECRET)) {
                if (kind.equals("error")) {
                    throw new StackOverflowError(SECRET);
                }
                throw new IllegalStateException(SECRET);
            }
            return vectorsFor(inputs);
        }).when(embeddingPort).embed(anyList());

        worker.runPending();

        assertFailed(failingJob);
        assertOldKept(boardId, old);
        assertThat(jobRow(otherJob)).containsEntry("state", "SUCCESS");
        assertThat(activePostId(otherBoard)).isEqualTo(other);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    private void failSearch(String operation, Stubber stubber) {
        switch (operation) {
            case "ensureIndex" -> stubber.when(searchPort).ensureIndex(anyString());
            case "index" -> stubber.when(searchPort).index(anyList());
            case "refresh" -> stubber.when(searchPort).refresh();
            default -> stubber.when(searchPort).findDocumentIds(any());
        }
    }

    private void verifySearch(String operation, int count) {
        switch (operation) {
            case "ensureIndex" -> verify(searchPort, times(count)).ensureIndex(anyString());
            case "index" -> verify(searchPort, times(count)).index(anyList());
            case "refresh" -> verify(searchPort, times(count)).refresh();
            default -> verify(searchPort, times(count)).findDocumentIds(any());
        }
    }

    private static ChunkDocument withEmbedding(ChunkDocument d, float[] embedding) {
        return new ChunkDocument(d.boardId(), d.postId(), d.chunkId(), d.parentId(), d.type(), d.categoryPath(),
                d.title(), d.content(), d.breadcrumbText(), d.clauseNo(), d.fileId(), d.sourceAnchor(),
                d.relations(), d.effectiveFrom(), d.effectiveTo(), embedding);
    }
}
