package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.search.port.SearchException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 색인과 발행 전환의 성공 경로(B1~B5, A4, A5). */
class IndexingWorkerPublishTest extends IndexingWorkerTestSupport {

    @Test
    void indexesEveryChunkWithContentAndSkipsOthers() throws Exception {
        long boardId = createBoard();
        long postId = createPostIn(boardId);
        saveChunks(postId, String.join(",",
                chunk("group", null, "GROUP", "휴가규정", ""),
                chunk("a", "group", "CONTENT", "연차", "연차 휴가"),
                chunk("b", "group", "TABLE", "일수", "휴가 일수"),
                chunk("blank", "group", "CONTENT", "빈 본문", "지울 본문")), "").andExpect(status().isOk());
        approve(postId).andExpect(status().isOk());
        jdbc.update("update post_chunks set content = ' \t\n ' where post_id = ? and title = '빈 본문'", postId);

        long jobId = publishAndRun(postId);

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS").containsEntry("total", 2)
                .containsEntry("processed", 2).containsEntry("attempt", 1).containsEntry("error", null);
        assertThat(documentIds(postId)).containsExactlyInAnyOrder(
                postId + ":" + chunkId(postId, "연차"), postId + ":" + chunkId(postId, "일수"));
        assertThat(batches.stream().mapToInt(List::size).sum()).isEqualTo(2);
    }

    @Test
    void buildsEmbeddingInputAndDocumentFields() throws Exception {
        long boardId = createBoard();
        long postId = createPostIn(boardId);
        long fileId = jdbc.queryForObject("insert into post_files (post_id, storage_key, original_name, mime, sha256, "
                + "page_count, created_at, updated_at) values (?, 'key', '규정.pdf', 'application/pdf', ?, 3, now(), "
                + "now()) returning file_id", Long.class, postId, "0".repeat(64));
        String pdf = "{\"fileId\":%d,\"pageStart\":1,\"pageEnd\":2},{\"fileId\":%d,\"pageStart\":3,\"pageEnd\":3}"
                .formatted(fileId, fileId);
        saveChunks(postId, String.join(",",
                chunk("top", null, "GROUP", "휴가규정", ""),
                chunk("mid", "top", "GROUP", "경조사 휴가", ""),
                chunk("leaf", "mid", "EXCEPTION", "제12조 경조사 휴가", "부모 사망 시 경조사 휴가를 준다", "제12조",
                        "2026-01-01", pdf),
                chunk("alone", null, "CONTENT", "목적", "이 규정의 목적")),
                relation("leaf", "alone", "REFERENCE")).andExpect(status().isOk());
        approve(postId).andExpect(status().isOk());

        long jobId = publishAndRun(postId);

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS");
        assertThat(batches.stream().flatMap(List::stream)).containsExactlyInAnyOrder(
                "게시판: 복지규정\n카테고리: 휴가규정 > 경조사 휴가\n제목: 제12조 경조사 휴가\n본문: 부모 사망 시 경조사 휴가를 준다",
                "게시판: 복지규정\n제목: 목적\n본문: 이 규정의 목적");
        long leaf = chunkId(postId, "제12조 경조사 휴가");
        long alone = chunkId(postId, "목적");
        Map<?, ?> document = documents(postId).get(postId + ":" + leaf);
        assertThat(document.get("boardId")).isEqualTo(String.valueOf(boardId));
        assertThat(document.get("postId")).isEqualTo(String.valueOf(postId));
        assertThat(document.get("chunkId")).isEqualTo(String.valueOf(leaf));
        assertThat(document.get("parentId")).isEqualTo(String.valueOf(chunkId(postId, "경조사 휴가")));
        assertThat(document.get("type")).isEqualTo("EXCEPTION");
        assertThat(document.get("categoryPath")).isEqualTo(List.of("휴가규정", "경조사 휴가"));
        assertThat(document.get("title")).isEqualTo("제12조 경조사 휴가");
        assertThat(document.get("content")).isEqualTo("부모 사망 시 경조사 휴가를 준다");
        assertThat(document.get("breadcrumbText")).isEqualTo("복지규정 > 휴가규정 > 경조사 휴가");
        assertThat(document.get("clauseNo")).isEqualTo("제12조");
        assertThat(document.get("effectiveFrom")).isEqualTo("2026-01-01");
        assertThat(document.get("effectiveTo")).isNull();
        assertThat(document.get("fileId")).isEqualTo(List.of(String.valueOf(fileId)));
        assertThat(document.get("sourceAnchor")).isEqualTo(List.of(
                Map.of("sourceKind", "PDF", "fileId", String.valueOf(fileId), "pageStart", 1, "pageEnd", 2),
                Map.of("sourceKind", "PDF", "fileId", String.valueOf(fileId), "pageStart", 3, "pageEnd", 3)));
        assertThat(document.get("relations")).isEqualTo(
                List.of(Map.of("targetChunkId", String.valueOf(alone), "relationType", "REFERENCE")));
        assertThat((List<?>) document.get("embedding")).hasSize(1024);
        Map<?, ?> top = documents(postId).get(postId + ":" + alone);
        assertThat(top.get("parentId")).isNull();
        assertThat(top.get("categoryPath")).isEqualTo(List.of());
        assertThat(top.get("breadcrumbText")).isEqualTo("복지규정");
        assertThat(top.get("fileId")).isEqualTo(List.of());
        assertThat(top.get("sourceAnchor")).isEqualTo(List.of(Map.of("sourceKind", "MANUAL")));
        assertThat(top.get("relations")).isEqualTo(List.of());
    }

    @Test
    void switchesActivePostAndSchedulesCleanupOfOldPost() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        Timestamp oldPublishedAt = publishedAt(old);
        long next = postWith(boardId, contents("새 연차 휴가 규정"));

        long jobId = publishAndRun(next);

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS").containsEntry("processed", 1);
        assertThat(activePostId(boardId)).isEqualTo(next);
        assertThat(postStatus(next)).isEqualTo("PUBLISHED");
        assertThat(postStatus(old)).isEqualTo("ARCHIVED");
        assertThat(publishedAt(next)).isAfter(oldPublishedAt);
        assertThat(publishedAt(old)).isEqualTo(oldPublishedAt);
        assertThat(secondsUntilDue(old)).isBetween(240.0, 301.0);
        assertThat(countCleanups(next)).isZero();
        // 5분이 지나기 전에는 지우지 않는다
        worker.runPending();
        assertThat(documentIds(old)).hasSize(2);
        assertThat(countCleanups(old)).isEqualTo(1);
    }

    @Test
    void cleansOnlyOldPostOfTheSameBoard() throws Exception {
        long otherBoard = createBoard();
        long other = publishedPost(otherBoard);
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents("새 연차 휴가 규정"));
        publishAndRun(next);

        makeCleanupsDue();
        worker.runPending();

        assertThat(documentIds(old)).isEmpty();
        assertThat(documentIds(next)).isEqualTo(expectedDocumentIds(next));
        assertThat(countCleanups(old)).isZero();
        assertOldKept(otherBoard, other);
    }

    @Test
    void republishesArchivedPostFromScratch() throws Exception {
        long boardId = createBoard();
        long first = publishedPost(boardId);
        Timestamp firstPublishedAt = publishedAt(first);
        long second = postWith(boardId, contents("새 연차 휴가 규정"));
        publishAndRun(second);
        assertThat(countCleanups(first)).isEqualTo(1);
        batches.clear();

        long jobId = publishAndRun(first);

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS").containsEntry("processed", 2);
        assertThat(batches.stream().mapToInt(List::size).sum()).isEqualTo(2);
        assertOldKept(boardId, first);
        assertThat(postStatus(second)).isEqualTo("ARCHIVED");
        assertThat(publishedAt(first)).isAfter(firstPublishedAt);
        assertThat(countCleanups(first)).isZero();
        assertThat(countCleanups(second)).isEqualTo(1);
    }

    @Test
    void reportsProgressPerBatchAndPassesThroughVerifying() throws Exception {
        long postId = postWith(createBoard(), contents(descending(9)));
        long jobId = requestPublish(postId);
        List<Object> progress = new ArrayList<>();
        doAnswer(invocation -> {
            Map<String, Object> row = jobRow(jobId);
            progress.add(row.get("state") + " " + row.get("processed"));
            return vectorsFor(invocation.getArgument(0));
        }).when(embeddingPort).embed(anyList());
        doAnswer(invocation -> {
            Map<String, Object> row = jobRow(jobId);
            progress.add(row.get("state") + " " + row.get("processed"));
            return invocation.callRealMethod();
        }).when(searchPort).findDocumentIds(any());

        worker.runPending();

        assertThat(progress).containsExactly("RUNNING 0", "RUNNING 4", "RUNNING 8", "VERIFYING 9");
        getJson("/api/jobs/{id}", jobId).andExpect(status().isOk());
        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS").containsEntry("processed", 9);
    }

    @Test
    void publishesAfterRetryWithoutDuplicateDocuments() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents(descending(6)));
        doAnswer(invocation -> vectorsFor(invocation.getArgument(0)))
                .doThrow(new EmbeddingException(EmbeddingException.Reason.INVALID, "거절"))
                .when(embeddingPort).embed(anyList());
        // 일부 문서와 정리 기록이 남은 채로 재시도한다
        doThrow(new SearchException(SearchException.Reason.UNAVAILABLE, "삭제 실패"))
                .when(searchPort).deletePost(any(), any());
        long jobId = publishAndRun(next);
        assertFailed(jobId);
        assertThat(documentIds(next)).hasSize(4);
        assertThat(countCleanups(next)).isEqualTo(1);
        doAnswer(invocation -> vectorsFor(invocation.getArgument(0))).when(embeddingPort).embed(anyList());

        retry(jobId).andExpect(status().isAccepted());
        worker.runPending();

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS").containsEntry("processed", 6)
                .containsEntry("attempt", 1).containsEntry("error", null);
        assertThat(activePostId(boardId)).isEqualTo(next);
        assertThat(postStatus(old)).isEqualTo("ARCHIVED");
        assertThat(documentIds(next)).hasSize(6).isEqualTo(expectedDocumentIds(next));
        assertThat(countCleanups(next)).isZero();
    }

    private Timestamp publishedAt(long postId) {
        return jdbc.queryForObject("select published_at from posts where post_id = ?", Timestamp.class, postId);
    }
}
