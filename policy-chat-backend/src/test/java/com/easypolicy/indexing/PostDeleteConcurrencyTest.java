package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 삭제와 다른 요청이 실제 PostgreSQL에서 겹칠 때의 결과(B-11, B-12). 게시판 행이나 글 행을 잠가 요청을 대기시킨 뒤 풀어
 * 겹쳐 실행하고, 먼저 끝난 쪽에 따라 계약된 결과 둘 중 하나가 나오는지 본다. 시간 제한으로 교착이 없음을 확인한다.
 */
@Timeout(120)
class PostDeleteConcurrencyTest extends PostDeleteTestSupport {

    private static final int ROUNDS = 5;

    @Test
    void deleteAndPublishRequestEndInEitherContractedOrder() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long boardId = createBoard();
            long postId = approvedPost(boardId);

            List<ResultActions> results = concurrently(boardId, List.of(
                    () -> deletePost(postId),
                    () -> publish(postId, "key-" + postId)));

            int deleted = statusOf(results.get(0));
            int published = statusOf(results.get(1));
            if (deleted == 204) {
                assertThat(published).isEqualTo(404);
                assertThat(rowsOf(postId)).isEqualTo(noRows());
                assertThat(countJobs(boardId)).isZero();
            } else {
                assertThat(deleted).isEqualTo(409);
                assertThat(published).isEqualTo(202);
                assertThat(rowsOf(postId).get("posts")).isEqualTo(1);
                assertThat(countJobs(boardId)).isEqualTo(1);
            }
            assertThat(activePostId(boardId)).isNull();
        }
    }

    @Test
    void deleteAndRetryEndInEitherContractedOrder() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long boardId = createBoard();
            long postId = approvedPost(boardId);
            long jobId = insertJob(boardId, postId, "failed-" + postId, "FAILED");

            List<ResultActions> results = concurrently(boardId, List.of(
                    () -> deletePost(postId),
                    () -> retry(jobId)));

            int deleted = statusOf(results.get(0));
            int retried = statusOf(results.get(1));
            if (deleted == 204) {
                assertThat(retried).isEqualTo(404);
                assertThat(rowsOf(postId)).isEqualTo(noRowsWithCleanups(1));
                assertThat(countJobs(boardId)).isZero();
            } else {
                assertThat(deleted).isEqualTo(409);
                assertThat(retried).isEqualTo(202);
                assertThat(countActiveJobs(boardId)).isEqualTo(1);
                assertThat(rowsOf(postId).get("posts")).isEqualTo(1);
            }
            assertThat(activePostId(boardId)).isNull();
        }
    }

    @Test
    void twoDeletesOfSamePostGiveOneSuccessAndOneDeleteFailed() throws Exception {
        long boardId = createBoard();
        long postId = richPost(boardId, true);
        insertJob(boardId, postId, "done", "SUCCESS");

        List<ResultActions> results = concurrently(boardId, List.of(
                () -> deletePost(postId),
                () -> deletePost(postId)));

        assertThat(List.of(statusOf(results.get(0)), statusOf(results.get(1)))).containsExactlyInAnyOrder(204, 404);
        ResultActions failed = statusOf(results.get(0)) == 404 ? results.get(0) : results.get(1);
        failed.andExpect(jsonPath("$.code").value("POST_DELETE_FAILED"));
        assertThat(rowsOf(postId)).isEqualTo(noRowsWithCleanups(1));
    }

    @Test
    void copyFirstKeepsCopyAndSharedFile() throws Exception {
        long boardId = createBoard();
        long original = richPost(boardId, true);
        long originalFile = jdbc.queryForObject("select min(file_id) from post_files where post_id = ?", Long.class,
                original);
        String sharedKey = storageKeyOf(originalFile);

        List<ResultActions> results = queuedOnPost(original,
                () -> postJson("", "/api/posts/{id}/copy", original),
                () -> deletePost(original));

        results.get(0).andExpect(status().isCreated());
        results.get(1).andExpect(status().isNoContent());
        long copyId = readNumber(results.get(0), "$.data.postId");
        assertThat(rowsOf(original)).isEqualTo(noRows());
        assertThat(jdbc.queryForObject("select source_post_id from posts where post_id = ?", Long.class, copyId))
                .isNull();
        assertThat(jdbc.queryForObject("select count(*) from post_chunks where post_id = ?", Integer.class, copyId))
                .isEqualTo(3);
        assertThat(postFileStorage.resolve(sharedKey)).exists();
        long copyFile = jdbc.queryForObject("select min(file_id) from post_files where post_id = ?", Long.class,
                copyId);
        getJson("/api/posts/{postId}/files/{fileId}", copyId, copyFile).andExpect(status().isOk());
    }

    @Test
    void deleteFirstMakesCopyNotFound() throws Exception {
        long boardId = createBoard();
        long original = richPost(boardId, true);
        int postsBefore = jdbc.queryForObject("select count(*) from posts where board_id = ?", Integer.class, boardId);

        List<ResultActions> results = queuedOnPost(original,
                () -> deletePost(original),
                () -> postJson("", "/api/posts/{id}/copy", original));

        results.get(0).andExpect(status().isNoContent());
        results.get(1).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
        assertThat(jdbc.queryForObject("select count(*) from posts where board_id = ?", Integer.class, boardId))
                .isEqualTo(postsBefore - 1);
    }

    @Test
    void uploadFirstLeavesDeleteWithContractedResult() throws Exception {
        long postId = createPostIn(createBoard());

        List<ResultActions> results = queuedOnPost(postId,
                () -> upload(postId, "%PDF-broken".getBytes()),
                () -> deletePost(postId));

        results.get(0).andExpect(status().isAccepted());
        int deleted = statusOf(results.get(1));
        if (deleted == 204) {
            assertThat(rowsOf(postId)).isEqualTo(noRows());
        } else {
            // 추출이 끝나지 않았을 때만 막힌다
            assertThat(deleted).isEqualTo(409);
            results.get(1).andExpect(jsonPath("$.code").value("POST_PARSING_IN_PROGRESS"));
            assertThat(rowsOf(postId).get("posts")).isEqualTo(1);
        }
    }

    @Test
    void deleteFirstMakesUploadNotFoundAndLeavesNoRows() throws Exception {
        long postId = createPostIn(createBoard());

        List<ResultActions> results = queuedOnPost(postId,
                () -> deletePost(postId),
                () -> upload(postId, "%PDF-broken".getBytes()));

        results.get(0).andExpect(status().isNoContent());
        results.get(1).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
        assertThat(rowsOf(postId)).isEqualTo(noRows());
    }
}
