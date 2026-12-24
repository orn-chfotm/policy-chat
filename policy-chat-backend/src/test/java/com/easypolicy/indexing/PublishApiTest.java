package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

/** 발행 요청 API. */
class PublishApiTest extends IndexingTestSupport {

    @ParameterizedTest
    @ValueSource(strings = {"APPROVED", "ARCHIVED"})
    void acceptsApprovedOrArchivedPost(String postStatus) throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        setPostStatus(postId, postStatus);

        ResultActions response = publish(postId, "key").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").isNumber())
                .andExpect(jsonPath("$.data.postId").value(postId))
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andExpect(jsonPath("$.data.attempt").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.processed").value(0))
                .andExpect(jsonPath("$.data.error").isEmpty());

        Map<String, Object> data = read(response, "$.data");
        assertThat(data).containsOnlyKeys("jobId", "postId", "state", "attempt", "total", "processed", "error");
        Map<String, Object> row = jobRow(readNumber(response, "$.data.jobId"));
        assertThat(row).containsEntry("board_id", boardId).containsEntry("post_id", postId)
                .containsEntry("idempotency_key", "key").containsEntry("fence", 0L);
        assertThat((String) row.get("model_profile")).startsWith("bge-m3@sha256:");
        // 발행 요청만으로는 글과 게시판이 바뀌지 않는다
        getJson("/api/posts/{id}", postId).andExpect(jsonPath("$.data.post.status").value(postStatus));
        getJson("/api/boards/{id}/posts", boardId).andExpect(jsonPath("$.data.activePostId").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "PUBLISHED"})
    void rejectsPostThatIsNotPublishable(String postStatus) throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        setPostStatus(postId, postStatus);

        publish(postId, "key").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_PUBLISHABLE"));
        assertThat(countJobs(boardId)).isZero();
    }

    @Test
    void rejectsUnknownPost() throws Exception {
        publish(0, "key").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void requiresKeyOfOneToHundredCharacters() throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);

        mvc.perform(post("/api/posts/{id}/publish", postId)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        for (String key : List.of("", "   ", "k".repeat(101))) {
            publish(postId, key).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        assertThat(countJobs(boardId)).isZero();

        publish(postId, "k".repeat(100)).andExpect(status().isAccepted());
        long other = createBoard();
        publish(approvedPost(other), "k").andExpect(status().isAccepted());
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "RUNNING", "VERIFYING", "SUCCESS", "FAILED"})
    void returnsExistingJobForSameKeyInAnyState(String state) throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        long jobId = readNumber(publish(postId, "key").andExpect(status().isAccepted()), "$.data.jobId");
        setJobState(jobId, state);
        // 발행이 끝난 뒤의 같은 요청도 409가 아니다
        setPostStatus(postId, "PUBLISHED");

        publish(postId, "key").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").value(jobId))
                .andExpect(jsonPath("$.data.state").value(state));
        assertThat(countJobs(boardId)).isEqualTo(1);
    }

    @Test
    void treatsSameKeyOnAnotherPostAsNewRequest() throws Exception {
        long boardId = createBoard();
        long first = approvedPost(boardId);
        long second = approvedPost(boardId);
        long firstJob = readNumber(publish(first, "key").andExpect(status().isAccepted()), "$.data.jobId");
        setJobState(firstJob, "FAILED");

        long secondJob = readNumber(publish(second, "key").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.postId").value(second)), "$.data.jobId");

        assertThat(secondJob).isNotEqualTo(firstJob);
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "RUNNING", "VERIFYING"})
    void rejectsWhileAnotherJobOfBoardIsInProgress(String state) throws Exception {
        long boardId = createBoard();
        long first = approvedPost(boardId);
        long second = approvedPost(boardId);
        insertJob(boardId, first, "first", state);

        publish(second, "second").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INDEXING_JOB_IN_PROGRESS"));
        // 같은 글이라도 키가 다르면 새 요청이다
        publish(first, "other").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INDEXING_JOB_IN_PROGRESS"));
        assertThat(countJobs(boardId)).isEqualTo(1);

        long otherBoard = createBoard();
        publish(approvedPost(otherBoard), "second").andExpect(status().isAccepted());
    }

    @Test
    void checksPostStatusBeforeJobInProgress() throws Exception {
        long boardId = createBoard();
        insertJob(boardId, approvedPost(boardId), "first", "RUNNING");

        publish(createPostIn(boardId), "second").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_PUBLISHABLE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUCCESS", "FAILED"})
    void acceptsAfterPreviousJobFinished(String state) throws Exception {
        long boardId = createBoard();
        insertJob(boardId, approvedPost(boardId), "first", state);

        publish(approvedPost(boardId), "second").andExpect(status().isAccepted());
    }

    @Test
    void createsOneJobForConcurrentRequestsWithSameKey() throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        List<Callable<ResultActions>> requests = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            requests.add(() -> publish(postId, "key"));
        }

        List<ResultActions> results = concurrently(boardId, requests);

        assertThat(results).extracting(IndexingTestSupport::statusOf).containsOnly(202);
        List<Long> jobIds = new ArrayList<>();
        for (ResultActions result : results) {
            jobIds.add(readNumber(result, "$.data.jobId"));
        }
        assertThat(jobIds).containsOnly(jobIds.getFirst());
        assertThat(countJobs(boardId)).isEqualTo(1);
    }

    @Test
    void createsOneActiveJobForConcurrentRequestsWithDifferentKeys() throws Exception {
        long boardId = createBoard();
        List<Callable<ResultActions>> requests = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            long postId = approvedPost(boardId);
            String key = "key-" + i;
            requests.add(() -> publish(postId, key));
        }

        List<ResultActions> results = concurrently(boardId, requests);

        assertThat(results).extracting(IndexingTestSupport::statusOf)
                .containsExactlyInAnyOrder(202, 409, 409, 409, 409);
        for (ResultActions result : results) {
            if (statusOf(result) == 409) {
                result.andExpect(jsonPath("$.code").value("INDEXING_JOB_IN_PROGRESS"));
            }
        }
        assertThat(countActiveJobs(boardId)).isEqualTo(1);
    }

    @Test
    void readsPostStatusAfterLockingBoard() throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);

        whileBoardLocked(boardId, () -> publish(postId, "key"),
                locked -> locked.update("update posts set status = 'PUBLISHED' where post_id = ?", postId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_PUBLISHABLE"));
        assertThat(countJobs(boardId)).isZero();
    }

    @Test
    void readsJobsAfterLockingBoard() throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        long other = approvedPost(boardId);

        whileBoardLocked(boardId, () -> publish(postId, "key"),
                locked -> insertJob(locked, boardId, other, "other", "RUNNING"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INDEXING_JOB_IN_PROGRESS"));
        assertThat(countJobs(boardId)).isEqualTo(1);
    }

    @Test
    void countsOnlyChunksWithContentRegardlessOfType() throws Exception {
        long boardId = createBoard();
        long postId = createPostIn(boardId);
        saveChunks(postId, String.join(",",
                node("empty", null, null, "GROUP", "", ""),
                node("filled", null, null, "GROUP", "", ""),
                node("a", null, "empty", "CONTENT", "연차", ""),
                node("b", null, "filled", "TABLE", "표", ""),
                node("c", null, "filled", "CONTENT", "지울 본문", "")), "").andExpect(status().isOk());
        approve(postId).andExpect(status().isOk());
        // API로는 만들 수 없는 값이다. 유형이 아니라 본문으로 세는지 확인한다
        jdbc.update("update post_chunks set content = '그룹 설명' where post_id = ? and title = '제목 filled'", postId);
        jdbc.update("update post_chunks set content = ' \t\n ' where post_id = ? and title = '제목 c'", postId);

        publish(postId, "key").andExpect(status().isAccepted()).andExpect(jsonPath("$.data.total").value(3));
    }

    @Test
    void documentsIndexingApis() throws Exception {
        ResultActions docs = getJson("/v3/api-docs").andExpect(status().isOk());

        requireDocumentedFailures(docs, "$.paths['/api/posts/{id}/publish'].post", "400", "404", "409");
        requireDocumentedFailures(docs, "$.paths['/api/jobs/{id}'].get", "404");
        requireDocumentedFailures(docs, "$.paths['/api/posts/{id}/indexing-jobs'].get", "404");
        requireDocumentedFailures(docs, "$.paths['/api/jobs/{id}/retry'].post", "404", "409");
        docs.andExpect(jsonPath("$.paths['/api/posts/{id}/publish'].post.responses['202']").exists())
                .andExpect(jsonPath("$.paths['/api/jobs/{id}/retry'].post.responses['202']").exists());
    }

    private static void requireDocumentedFailures(ResultActions docs, String operation, String... statuses)
            throws Exception {
        docs.andExpect(jsonPath(operation + ".summary").isNotEmpty());
        for (String code : statuses) {
            docs.andExpect(jsonPath(operation + ".responses['" + code + "'].content['*/*'].schema.$ref")
                    .value("#/components/schemas/FailResponse"));
        }
    }
}
