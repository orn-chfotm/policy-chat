package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.search.port.SearchException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 게시글 삭제 API(D-32): 대상 제한, 관련 행 삭제, 복제본과 공유 파일, 정리 기록. */
class PostDeleteApiTest extends PostDeleteTestSupport {

    // 1. 상태별 삭제 (B-1, B-4)

    @Test
    void deletesDraftAndLaterGetIsNotFound() throws Exception {
        long postId = richPost(createBoard(), false);

        deletePost(postId).andExpect(status().isNoContent()).andExpect(content().string(""));

        getJson("/api/posts/{id}", postId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void deletesApprovedPostEvenWhenIndexingFailed() throws Exception {
        long boardId = createBoard();
        long postId = richPost(boardId, true);
        insertJob(boardId, postId, "failed-1", "FAILED");

        deletePost(postId).andExpect(status().isNoContent());

        getJson("/api/posts/{id}", postId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
        assertThat(rowsOf(postId)).isEqualTo(noRowsWithCleanups(1));
    }

    @Test
    void deletesArchivedPost() throws Exception {
        long boardId = createBoard();
        long postId = richPost(boardId, true);
        insertJob(boardId, postId, "done-1", "SUCCESS");
        setPostStatus(postId, "ARCHIVED");

        deletePost(postId).andExpect(status().isNoContent());

        getJson("/api/posts/{id}", postId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    // 2. 409와 무변경, 검사 순서 (B-2, B-3, B-13)

    @Test
    void rejectsActivePostAndChangesNothing() throws Exception {
        long boardId = createBoard();
        long postId = publishedPost(boardId);
        Map<String, Integer> before = rowsOf(postId);

        deletePost(postId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_PUBLISHED_NOT_DELETABLE"))
                .andExpect(jsonPath("$.message").value("발행 중인 글은 삭제할 수 없습니다."));

        assertThat(rowsOf(postId)).isEqualTo(before);
        assertThat(activePostId(boardId)).isEqualTo(postId);
        assertThat(documentIds(postId)).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "RUNNING", "VERIFYING"})
    void rejectsPostWithRunningIndexingJobAndKeepsFinishedJobs(String state) throws Exception {
        long boardId = createBoard();
        long postId = richPost(boardId, true);
        insertJob(boardId, postId, "finished", "FAILED");
        insertJob(boardId, postId, "running", state);
        Map<String, Integer> before = rowsOf(postId);

        deletePost(postId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_INDEXING_IN_PROGRESS"))
                .andExpect(jsonPath("$.message").value("이 글을 발행하는 중입니다. 발행이 끝난 뒤 다시 시도해주세요."));

        assertThat(rowsOf(postId)).isEqualTo(before);
        assertThat(before.get("indexing_jobs")).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "RUNNING"})
    void rejectsPostWhoseExtractionIsNotFinishedAndChangesNothing(String state) throws Exception {
        long boardId = createBoard();
        long postId = richPost(boardId, false);
        long fileId = jdbc.queryForObject("select min(file_id) from post_files where post_id = ?", Long.class, postId);
        insertParseJob(postId, fileId, state);
        // 색인 Job은 검사 순서상 먼저 지워지지만 409이면 되돌아가야 한다
        insertJob(boardId, postId, "finished", "FAILED");
        Map<String, Integer> before = rowsOf(postId);

        deletePost(postId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_PARSING_IN_PROGRESS"))
                .andExpect(jsonPath("$.message").value("파일에서 텍스트를 추출하는 중입니다. 끝난 뒤 다시 시도해주세요."));

        assertThat(rowsOf(postId)).isEqualTo(before);
        assertThat(postFileStorage.resolve(storageKeyOf(fileId))).exists();
    }

    @Test
    void checksActivePostBeforeIndexingBeforeParsing() throws Exception {
        long boardId = createBoard();
        long active = publishedPost(boardId);
        long fileId = attachFile(active);
        insertParseJob(active, fileId, "PENDING");
        insertJob(boardId, active, "running", "RUNNING");
        deletePost(active).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_PUBLISHED_NOT_DELETABLE"));

        long other = richPost(createBoard(), true);
        long otherBoard = jdbc.queryForObject("select board_id from posts where post_id = ?", Long.class, other);
        long otherFile = jdbc.queryForObject("select min(file_id) from post_files where post_id = ?", Long.class,
                other);
        insertParseJob(other, otherFile, "PENDING");
        insertJob(otherBoard, other, "running", "RUNNING");
        deletePost(other).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_INDEXING_IN_PROGRESS"));
    }

    // 3. 404 (B-5)

    @Test
    void returnsDeleteFailedForUnknownAndAlreadyDeletedPost() throws Exception {
        deletePost(0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST_DELETE_FAILED"))
                .andExpect(jsonPath("$.message").value("이미 삭제된 게시글입니다."));
        deletePost(Long.MAX_VALUE).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_DELETE_FAILED"));

        long postId = richPost(createBoard(), false);
        deletePost(postId).andExpect(status().isNoContent());
        deletePost(postId).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST_DELETE_FAILED"))
                .andExpect(jsonPath("$.message").value("이미 삭제된 게시글입니다."));
    }

    // 4. 자식 행 삭제와 다른 글 보존 (B-6)

    @Test
    void deletesAllChildRowsAndKeepsOtherPosts() throws Exception {
        long boardId = createBoard();
        long target = richPost(boardId, true);
        insertJob(boardId, target, "done", "SUCCESS");
        long sibling = richPost(boardId, true);
        insertJob(boardId, sibling, "sibling-done", "SUCCESS");
        long otherBoardPost = richPost(createBoard(), false);
        Map<String, Integer> target0 = rowsOf(target);
        assertThat(target0.get("post_chunks")).isEqualTo(3);
        // 출처 없는 청크 2개는 MANUAL 출처가 자동 생성되어 PDF 1 + MANUAL 2 = 3
        assertThat(target0.get("post_chunk_sources")).isEqualTo(3);
        assertThat(target0.get("chunk_relations")).isEqualTo(1);
        assertThat(target0.get("post_files")).isEqualTo(1);
        assertThat(target0.get("parse_jobs")).isEqualTo(1);
        assertThat(target0.get("indexing_jobs")).isEqualTo(1);
        Map<String, Integer> siblingBefore = rowsOf(sibling);
        Map<String, Integer> otherBefore = rowsOf(otherBoardPost);

        deletePost(target).andExpect(status().isNoContent());

        assertThat(rowsOf(target)).isEqualTo(noRowsWithCleanups(1));
        assertThat(rowsOf(sibling)).isEqualTo(siblingBefore);
        assertThat(rowsOf(otherBoardPost)).isEqualTo(otherBefore);
    }

    // 5. 복제본과 공유 파일 (B-7, B-8)

    @Test
    void keepsCopyAndSharedFileAndClearsSourcePostId() throws Exception {
        long boardId = createBoard();
        long original = richPost(boardId, true);
        long originalFile = jdbc.queryForObject("select min(file_id) from post_files where post_id = ?", Long.class,
                original);
        String sharedKey = storageKeyOf(originalFile);
        long copyId = readNumber(postJson("", "/api/posts/{id}/copy", original).andExpect(status().isCreated()),
                "$.data.postId");
        long copyFile = jdbc.queryForObject("select min(file_id) from post_files where post_id = ?", Long.class,
                copyId);
        Object copyUpdatedAt = jdbc.queryForObject("select updated_at from posts where post_id = ?",
                java.sql.Timestamp.class, copyId);
        Map<String, Integer> copyBefore = rowsOf(copyId);
        assertThat(jdbc.queryForObject("select source_post_id from posts where post_id = ?", Long.class, copyId))
                .isEqualTo(original);

        deletePost(original).andExpect(status().isNoContent());

        assertThat(rowsOf(original)).isEqualTo(noRows());
        assertThat(jdbc.queryForObject("select source_post_id from posts where post_id = ?", Long.class, copyId))
                .isNull();
        assertThat(jdbc.queryForObject("select updated_at from posts where post_id = ?", java.sql.Timestamp.class,
                copyId)).isEqualTo(copyUpdatedAt);
        assertThat(rowsOf(copyId)).isEqualTo(copyBefore);
        assertThat(postFileStorage.resolve(sharedKey)).exists();
        getJson("/api/posts/{postId}/files/{fileId}", copyId, copyFile).andExpect(status().isOk())
                .andExpect(content().bytes("%PDF-test".getBytes()));
    }

    // 6. 공유되지 않는 파일은 커밋 뒤 삭제 (B-8)

    @Test
    void deletesUnsharedFilesFromStorageAfterCommit() throws Exception {
        long boardId = createBoard();
        long original = richPost(boardId, true);
        long sharedFile = jdbc.queryForObject("select min(file_id) from post_files where post_id = ?", Long.class,
                original);
        postJson("", "/api/posts/{id}/copy", original).andExpect(status().isCreated());
        long ownFile = attachFile(original);
        String sharedKey = storageKeyOf(sharedFile);
        String ownKey = storageKeyOf(ownFile);
        assertThat(postFileStorage.resolve(ownKey)).exists();

        deletePost(original).andExpect(status().isNoContent());

        assertThat(postFileStorage.resolve(ownKey)).doesNotExist();
        assertThat(postFileStorage.resolve(sharedKey)).exists();
    }

    @Test
    void deletesOnlyFileOfPostFromStorage() throws Exception {
        long postId = richPost(createBoard(), false);
        String key = storageKeyOf(jdbc.queryForObject("select min(file_id) from post_files where post_id = ?",
                Long.class, postId));

        deletePost(postId).andExpect(status().isNoContent());

        assertThat(postFileStorage.resolve(key)).doesNotExist();
    }

    // 8. 정리 기록 (B-10)

    @Test
    void createsCleanupRecordDueNowWhenPostHadIndexingJob() throws Exception {
        long boardId = createBoard();
        long postId = richPost(boardId, true);
        insertJob(boardId, postId, "failed", "FAILED");
        assertThat(countCleanups(postId)).isZero();

        deletePost(postId).andExpect(status().isNoContent());

        assertThat(countCleanups(postId)).isEqualTo(1);
        assertThat(secondsUntilDue(postId)).isBetween(-30.0, 5.0);
        assertThat(jdbc.queryForObject("select board_id from index_cleanups where post_id = ?", Long.class, postId))
                .isEqualTo(boardId);
    }

    @Test
    void keepsDueAtOfExistingCleanupRecord() throws Exception {
        long boardId = createBoard();
        long postId = richPost(boardId, true);
        insertJob(boardId, postId, "done", "SUCCESS");
        setPostStatus(postId, "ARCHIVED");
        insertCleanup(boardId, postId, 240);

        deletePost(postId).andExpect(status().isNoContent());

        assertThat(rowsOf(postId).get("posts")).isZero();
        assertThat(countCleanups(postId)).isEqualTo(1);
        assertThat(secondsUntilDue(postId)).isBetween(200.0, 241.0);
    }

    @Test
    void createsNoCleanupRecordWhenPostNeverHadIndexingJob() throws Exception {
        long postId = richPost(createBoard(), false);

        deletePost(postId).andExpect(status().isNoContent());

        assertThat(rowsOf(postId)).isEqualTo(noRows());
        assertThat(countCleanups(postId)).isZero();
    }

    @Test
    void cleanupWorkerRemovesEsDocumentsOfDeletedPost() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        long next = postWith(boardId, contents("새 연차 휴가 규정"));
        publishAndRun(next);
        assertThat(documentIds(old)).hasSize(2);
        assertThat(countCleanups(old)).isEqualTo(1);

        deletePost(old).andExpect(status().isNoContent());
        assertThat(rowsOf(old).get("posts")).isZero();
        assertThat(countCleanups(old)).isEqualTo(1);
        makeCleanupsDue();
        worker.runPending();

        assertThat(documentIds(old)).isEmpty();
        assertThat(countCleanups(old)).isZero();
        assertThat(documentIds(next)).hasSize(1);
    }

    @Test
    void postponesFailedCleanupOfDeletedPostAndRemovesItLater() throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        publishAndRun(postWith(boardId, contents("새 연차 휴가 규정")));
        deletePost(old).andExpect(status().isNoContent());
        makeCleanupsDue();
        doThrow(new SearchException(SearchException.Reason.UNAVAILABLE, "연결 실패"))
                .when(searchPort).deletePost(any(), any());

        worker.runPending();

        assertThat(countCleanups(old)).isEqualTo(1);
        // 재시도 간격 5분
        assertThat(secondsUntilDue(old)).isBetween(240.0, 301.0);
        assertThat(documentIds(old)).hasSize(2);

        doCallRealMethod().when(searchPort).deletePost(any(), any());
        makeCleanupsDue();
        worker.runPending();

        assertThat(documentIds(old)).isEmpty();
        assertThat(countCleanups(old)).isZero();
    }

    @Test
    void cleanupWorkerRemovesLeftoverDocumentsOfDeletedFailedPost() throws Exception {
        long postId = postWith(createBoard(), contents(descending(6)));
        // 첫 묶음만 색인되고 다음 묶음에서 실패한다. 실패 직후의 정리도 실패해 문서가 남는다
        doAnswer(invocation -> vectorsFor(invocation.getArgument(0)))
                .doThrow(new EmbeddingException(EmbeddingException.Reason.INVALID, "거절"))
                .when(embeddingPort).embed(anyList());
        doThrow(new SearchException(SearchException.Reason.UNAVAILABLE, "연결 실패"))
                .when(searchPort).deletePost(any(), any());
        long jobId = publishAndRun(postId);
        assertFailed(jobId);
        assertThat(postStatus(postId)).isEqualTo("APPROVED");

        deletePost(postId).andExpect(status().isNoContent());

        assertThat(documentIds(postId)).isNotEmpty();
        assertThat(countCleanups(postId)).isEqualTo(1);

        doCallRealMethod().when(searchPort).deletePost(any(), any());
        makeCleanupsDue();
        worker.runPending();

        assertThat(documentIds(postId)).isEmpty();
        assertThat(countCleanups(postId)).isZero();
    }

    // 스키마 (V3)

    @Test
    void v3ReplacedForeignKeysWithExpectedNamesAndRules() throws Exception {
        List<String> names = jdbc.queryForList("""
                select conname from pg_constraint
                where conrelid in ('index_cleanups'::regclass, 'posts'::regclass) and contype = 'f'""",
                String.class);
        assertThat(names).contains("fk_index_cleanups_board", "fk_posts_source_post")
                .doesNotContain("index_cleanups_board_id_post_id_fkey", "posts_source_post_id_fkey");
        // 'n' = ON DELETE SET NULL
        assertThat(jdbc.queryForObject("select confdeltype::text from pg_constraint where conname = ? "
                + "and conrelid = 'posts'::regclass", String.class, "fk_posts_source_post")).isEqualTo("n");
        // 글이 없어도 정리 기록을 둘 수 있다. 게시판은 있어야 한다
        long boardId = createBoard();
        long missingPostId = 900_000_000L;
        insertCleanup(boardId, missingPostId, 60);
        assertThat(countCleanups(missingPostId)).isEqualTo(1);
    }
}
