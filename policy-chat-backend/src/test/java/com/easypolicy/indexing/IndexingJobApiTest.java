package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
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

/** 색인 작업의 조회와 재시도 API. */
class IndexingJobApiTest extends IndexingTestSupport {

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "RUNNING", "VERIFYING", "SUCCESS", "FAILED"})
    void returnsJobAsStored(String state) throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        long jobId = insertJob(boardId, postId, "key", state);

        ResultActions response = getJson("/api/jobs/{id}", jobId).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(jobId))
                .andExpect(jsonPath("$.data.postId").value(postId))
                .andExpect(jsonPath("$.data.state").value(state))
                .andExpect(jsonPath("$.data.attempt").value(1))
                .andExpect(jsonPath("$.data.total").value(5))
                .andExpect(jsonPath("$.data.processed").value(2));

        Map<String, Object> data = read(response, "$.data");
        assertThat(data).containsOnlyKeys("jobId", "postId", "state", "attempt", "total", "processed", "error")
                .containsEntry("error", state.equals("FAILED") ? "색인에 실패했습니다." : null);
    }

    @Test
    void rejectsUnknownJobAndPost() throws Exception {
        getJson("/api/jobs/0").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INDEXING_JOB_NOT_FOUND"));
        retry(0).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INDEXING_JOB_NOT_FOUND"));
        getJson("/api/posts/0/indexing-jobs").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
    }

    @Test
    void listsJobsOfPostNewestFirst() throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        long other = approvedPost(boardId);
        getJson("/api/posts/{id}/indexing-jobs", postId).andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        long first = insertJob(boardId, postId, "first", "FAILED");
        insertJob(boardId, other, "other", "SUCCESS");
        long second = insertJob(boardId, postId, "second", "RUNNING");

        getJson("/api/posts/{id}/indexing-jobs", postId).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].jobId").value(second))
                .andExpect(jsonPath("$.data[1].jobId").value(first));
    }

    @ParameterizedTest
    @ValueSource(strings = {"APPROVED", "ARCHIVED"})
    void retriesFailedJobFromStart(String postStatus) throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        setPostStatus(postId, postStatus);
        long jobId = insertJob(boardId, postId, "key", "FAILED");
        jdbc.update("update indexing_jobs set attempt = 4, owner = 'old-worker', lease_until = now() where job_id = ?",
                jobId);

        retry(jobId).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").value(jobId))
                .andExpect(jsonPath("$.data.postId").value(postId))
                .andExpect(jsonPath("$.data.state").value("QUEUED"))
                .andExpect(jsonPath("$.data.attempt").value(0))
                .andExpect(jsonPath("$.data.total").value(5))
                .andExpect(jsonPath("$.data.processed").value(0))
                .andExpect(jsonPath("$.data.error").isEmpty());

        assertThat(jobRow(jobId)).containsEntry("owner", null).containsEntry("lease_until", null)
                .containsEntry("fence", 3L).containsEntry("model_profile", "bge-m3@sha256:fixed")
                .containsEntry("idempotency_key", "key");
        assertThat(countJobs(boardId)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "RUNNING", "VERIFYING", "SUCCESS"})
    void retriesOnlyFailedJob(String state) throws Exception {
        long boardId = createBoard();
        long jobId = insertJob(boardId, approvedPost(boardId), "key", state);

        retry(jobId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INDEXING_JOB_NOT_FAILED"));
        assertThat(jobRow(jobId)).containsEntry("state", state).containsEntry("attempt", 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"QUEUED", "RUNNING", "VERIFYING"})
    void rejectsRetryWhileAnotherJobIsInProgress(String state) throws Exception {
        long boardId = createBoard();
        long failed = insertJob(boardId, approvedPost(boardId), "failed", "FAILED");
        insertJob(boardId, approvedPost(boardId), "active", state);

        retry(failed).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INDEXING_JOB_IN_PROGRESS"));
        assertThat(jobRow(failed)).containsEntry("state", "FAILED").containsEntry("attempt", 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "PUBLISHED"})
    void rejectsRetryOfPostThatIsNotPublishable(String postStatus) throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        long jobId = insertJob(boardId, postId, "key", "FAILED");
        setPostStatus(postId, postStatus);

        retry(jobId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POST_NOT_PUBLISHABLE"));
        assertThat(jobRow(jobId)).containsEntry("state", "FAILED");
    }

    @Test
    void retriesOnceForConcurrentRequests() throws Exception {
        long boardId = createBoard();
        long jobId = insertJob(boardId, approvedPost(boardId), "key", "FAILED");
        List<Callable<ResultActions>> requests = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            requests.add(() -> retry(jobId));
        }

        List<ResultActions> results = concurrently(boardId, requests);

        assertThat(results).extracting(IndexingTestSupport::statusOf)
                .containsExactlyInAnyOrder(202, 409, 409, 409, 409);
        for (ResultActions result : results) {
            if (statusOf(result) == 409) {
                result.andExpect(jsonPath("$.code").value("INDEXING_JOB_NOT_FAILED"));
            }
        }
    }

    @Test
    void activatesOneJobForConcurrentRetriesOfDifferentJobs() throws Exception {
        long boardId = createBoard();
        long first = insertJob(boardId, approvedPost(boardId), "first", "FAILED");
        long second = insertJob(boardId, approvedPost(boardId), "second", "FAILED");

        List<ResultActions> results = concurrently(boardId, List.of(() -> retry(first), () -> retry(second)));

        assertThat(results).extracting(IndexingTestSupport::statusOf).containsExactlyInAnyOrder(202, 409);
        for (ResultActions result : results) {
            if (statusOf(result) == 409) {
                result.andExpect(jsonPath("$.code").value("INDEXING_JOB_IN_PROGRESS"));
            }
        }
        assertThat(countActiveJobs(boardId)).isEqualTo(1);
    }

    @Test
    void readsJobAndPostAfterLockingBoardOnRetry() throws Exception {
        long boardId = createBoard();
        long postId = approvedPost(boardId);
        long jobId = insertJob(boardId, postId, "key", "FAILED");

        whileBoardLocked(boardId, () -> retry(jobId),
                locked -> locked.update("update indexing_jobs set state = 'SUCCESS' where job_id = ?", jobId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INDEXING_JOB_NOT_FAILED"));

        setJobState(jobId, "FAILED");
        whileBoardLocked(boardId, () -> retry(jobId),
                locked -> locked.update("update posts set status = 'PUBLISHED' where post_id = ?", postId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_PUBLISHABLE"));
        assertThat(jobRow(jobId)).containsEntry("state", "FAILED");
    }
}
