package com.easypolicy.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import com.easypolicy.parsing.service.ParseJobService;
import com.easypolicy.parsing.service.ParseJobService.ParseTask;
import com.easypolicy.post.service.PostFileStorage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** 실제 PDF를 만들어 별도 프로세스의 추출까지 확인한다. */
class ParsingApiTest extends ApiTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PostFileStorage postFileStorage;

    @Autowired
    private ParseJobService parseJobService;

    @Test
    void extractsPagesAndTableIntoDraftChunks() throws Exception {
        long postId = createPost();
        saveChunks(postId, node("a", null, null, "CONTENT", "먼저 입력", ""), "").andExpect(status().isOk());
        byte[] pdf = pdf(List.of("Leave policy", "Second page"), true);

        long fileId = readNumber(upload(postId, pdf).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data[0].attempt").value(0)), "$.data[0].fileId");
        awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data[0].attempt").value(1))
                .andExpect(jsonPath("$.data[0].error").isEmpty());

        long pageChunk = readNumber(getJson("/api/posts/{id}/chunks", postId)
                .andExpect(jsonPath("$.data.chunks.length()").value(4))
                .andExpect(jsonPath("$.data.chunks[0].content").value("먼저 입력"))
                .andExpect(jsonPath("$.data.chunks[1].content").value("Leave policy"))
                .andExpect(jsonPath("$.data.chunks[1].sources[0].sourceKind").value("PDF"))
                .andExpect(jsonPath("$.data.chunks[1].sources[0].fileId").value(fileId))
                .andExpect(jsonPath("$.data.chunks[1].sources[0].pageStart").value(1))
                .andExpect(jsonPath("$.data.chunks[2].type").value("TABLE"))
                .andExpect(jsonPath("$.data.chunks[2].content").value("Type | Days\nAnnual | 15"))
                .andExpect(jsonPath("$.data.chunks[3].content").value("Second page"))
                .andExpect(jsonPath("$.data.chunks[3].sources[0].pageStart").value(2)), "$.data.chunks[1].id");
        getJson("/api/posts/{id}/chunks", postId).andExpect(jsonPath("$.data.chunks[2].parentId").value(pageChunk));

        getJson("/api/posts/{id}", postId).andExpect(jsonPath("$.data.files[0].originalName").value("규정.pdf"))
                .andExpect(jsonPath("$.data.files[0].pageCount").value(2));
        getJson("/api/posts/{postId}/files/{fileId}", postId, fileId).andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf")).andExpect(content().bytes(pdf));
        getJson("/api/posts/{postId}/files/{fileId}", createPost(), fileId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_FILE_NOT_FOUND"));
    }

    @Test
    void failsOnlyTheProblemFiles() throws Exception {
        long postId = createPost();
        upload(postId, "%PDF-broken".getBytes(), encrypted(), pdf(List.of("1", "2", "3", "4"), false),
                pdf(List.of(""), false), pdf(List.of("Good", "2", "3"), false)).andExpect(status().isAccepted());

        awaitJobs(postId)
                .andExpect(jsonPath("$.data[0].error").value("PDF를 읽을 수 없습니다. 파일이 손상되지 않았는지 확인해주세요."))
                .andExpect(jsonPath("$.data[1].error").value("암호가 걸린 PDF는 읽을 수 없습니다."))
                .andExpect(jsonPath("$.data[2].error").value("PDF는 3페이지까지 처리할 수 있습니다."))
                .andExpect(jsonPath("$.data[3].error").value("글자를 찾을 수 없습니다. 스캔한 이미지 PDF는 지원하지 않습니다."))
                .andExpect(jsonPath("$.data[3].state").value("FAILED"))
                .andExpect(jsonPath("$.data[4].state").value("SUCCEEDED"));
        getJson("/api/posts/{id}/chunks", postId).andExpect(jsonPath("$.data.chunks.length()").value(3))
                .andExpect(jsonPath("$.data.chunks[0].title").value("Good"));
    }

    @Test
    void uploadMakesOpenEditorConflict() throws Exception {
        long postId = createPost();
        String opened = read(getJson("/api/posts/{id}/chunks", postId), "$.data.updatedAt");
        upload(postId, pdf(List.of("Page"), false)).andExpect(status().isAccepted());
        awaitJobs(postId);
        saveChunks(postId, opened, "", "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_EDIT_CONFLICT"));
    }

    @Test
    void rejectsNonPdfMissingFileAndTooManyFiles() throws Exception {
        long postId = createPost();
        byte[] pdf = pdf(List.of("Page"), false);
        upload(postId, pdf, "hello".getBytes()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PARSING_FILE_NOT_PDF"));
        upload(postId).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        upload(0, pdf).andExpect(status().isNotFound());
        byte[][] eleven = new byte[11][];
        java.util.Arrays.fill(eleven, pdf);
        upload(postId, eleven).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_FILE_COUNT_EXCEEDED"));
        getJson("/api/posts/{id}/parse-jobs", postId).andExpect(jsonPath("$.data").isEmpty());
        getJson("/api/posts/0/parse-jobs").andExpect(status().isNotFound());
    }

    @Test
    void removesFileOnlyWhenNothingUsesIt() throws Exception {
        long postId = createPost();
        byte[] pdf = pdf(List.of("Page"), false);
        long fileId = readNumber(upload(postId, pdf), "$.data[0].fileId");
        awaitJobs(postId);
        removeFile(postId, fileId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_FILE_IN_USE"));
        removeFile(createPost(), fileId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_FILE_DELETE_FAILED"))
                .andExpect(jsonPath("$.message").value("이미 삭제된 파일입니다."));
        removeFile(0, fileId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_FILE_DELETE_FAILED"))
                .andExpect(jsonPath("$.message").value("이미 삭제된 파일입니다."));

        long copyId = readNumber(postJson("", "/api/posts/{id}/copy", postId), "$.data.postId");
        long copiedFileId = readNumber(getJson("/api/posts/{id}", copyId), "$.data.files[0].id");
        String storageKey = jdbc.queryForObject("select storage_key from post_files where file_id = ?", String.class,
                fileId);
        saveChunks(postId, "", "").andExpect(status().isOk());
        String updatedAt = read(getJson("/api/posts/{id}", postId), "$.data.post.updatedAt");

        removeFile(postId, fileId).andExpect(status().isNoContent());

        // 열어 둔 편집기의 저장을 막지 않는다. 복제한 글이 쓰는 원본은 남긴다
        getJson("/api/posts/{id}", postId).andExpect(jsonPath("$.data.files").isEmpty())
                .andExpect(jsonPath("$.data.post.updatedAt").value(updatedAt));
        getJson("/api/posts/{id}/parse-jobs", postId).andExpect(jsonPath("$.data").isEmpty());
        getJson("/api/posts/{postId}/files/{fileId}", copyId, copiedFileId).andExpect(status().isOk())
                .andExpect(content().bytes(pdf));

        saveChunks(copyId, "", "").andExpect(status().isOk());
        removeFile(copyId, copiedFileId).andExpect(status().isNoContent());
        assertThat(postFileStorage.resolve(storageKey)).doesNotExist();
    }

    @Test
    void doesNotRemoveFileWhileParsingOrAfterApprove() throws Exception {
        long postId = createPost();
        CountDownLatch release = holdExtraction();
        long fileId;
        try {
            fileId = readNumber(upload(postId, "%PDF-broken".getBytes()), "$.data[0].fileId");
            awaitRunning(postId);
            removeFile(postId, fileId).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("POST_PARSING_IN_PROGRESS"));
        } finally {
            release.countDown();
        }
        awaitJobs(postId);
        saveChunks(postId, node("a", null, null, "CONTENT", "본문", ""), "").andExpect(status().isOk());
        approve(postId).andExpect(status().isOk());

        removeFile(postId, fileId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_DRAFT"));
        long jobId = readNumber(getJson("/api/posts/{id}/parse-jobs", postId), "$.data[0].jobId");
        retry(postId, jobId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POST_NOT_DRAFT"));
    }

    @Test
    void retriesOnlyFailedJob() throws Exception {
        long postId = createPost();
        upload(postId, pdf(List.of("Page"), false));
        long jobId = readNumber(awaitJobs(postId), "$.data[0].jobId");
        retry(postId, jobId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARSING_JOB_NOT_FAILED"));
        retry(createPost(), jobId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PARSING_JOB_NOT_FOUND"));

        saveChunks(postId, "", "").andExpect(status().isOk());
        jdbc.update("update parse_jobs set state = 'FAILED', error = '실패' where job_id = ?", jobId);
        retry(postId, jobId).andExpect(status().isAccepted()).andExpect(jsonPath("$.data.state").value("PENDING"))
                .andExpect(jsonPath("$.data.error").isEmpty());

        awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data[0].attempt").value(2))
                .andExpect(jsonPath("$.data[0].error").isEmpty());
        getJson("/api/posts/{id}/chunks", postId).andExpect(jsonPath("$.data.chunks[0].content").value("Page"));
    }

    @Test
    void resumesJobLeftRunningByRestart() throws Exception {
        long postId = createPost();
        upload(postId, pdf(List.of("Page"), false));
        long jobId = readNumber(awaitJobs(postId), "$.data[0].jobId");
        saveChunks(postId, "", "").andExpect(status().isOk());

        // 서버가 추출 중에 멈춘 상태
        jdbc.update("update parse_jobs set state = 'RUNNING' where job_id = ?", jobId);

        awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data[0].attempt").value(2));
        getJson("/api/posts/{id}/chunks", postId).andExpect(jsonPath("$.data.chunks.length()").value(1));
    }

    @Test
    void failsJobInterruptedTooOftenButAllowsOneMoreRetry() throws Exception {
        long postId = createPost();
        upload(postId, pdf(List.of("Page"), false));
        long jobId = readNumber(awaitJobs(postId), "$.data[0].jobId");
        saveChunks(postId, "", "").andExpect(status().isOk());

        jdbc.update("update parse_jobs set state = 'RUNNING', attempt = 3 where job_id = ?", jobId);

        awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("FAILED"))
                .andExpect(jsonPath("$.data[0].attempt").value(3))
                .andExpect(jsonPath("$.data[0].error").value("처리가 반복해서 중단됐습니다. 잠시 뒤 다시 시도해주세요."));
        retry(postId, jobId).andExpect(status().isAccepted());
        awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data[0].attempt").value(4));
    }

    @Test
    void recoversWhenResultCannotBeSavedOnce() throws Exception {
        long postId = createPost();
        // 첫 시도에서는 성공도 실패도 저장하지 못한다
        rejectJobUpdate(postId, "new.state in ('SUCCEEDED', 'FAILED') and old.attempt = 1");
        try {
            upload(postId, pdf(List.of("Page"), false));
            awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.data[0].attempt").value(2));
            getJson("/api/posts/{id}/chunks", postId).andExpect(jsonPath("$.data.chunks.length()").value(1));
        } finally {
            allowJobUpdate();
        }
    }

    @Test
    void stopsRetryingWhenResultCanNeverBeSaved() throws Exception {
        long postId = createPost();
        // 성공과 작업 처리의 실패 기록은 늘 저장하지 못하고, 중단 복구의 기록만 저장한다
        rejectJobUpdate(postId, "new.state = 'SUCCEEDED' or new.error like '처리 중 오류%'");
        try {
            upload(postId, pdf(List.of("Page"), false));
            awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("FAILED"))
                    .andExpect(jsonPath("$.data[0].attempt").value(3));
            getJson("/api/posts/{id}/chunks", postId).andExpect(jsonPath("$.data.chunks").isEmpty());
        } finally {
            allowJobUpdate();
        }
    }

    @Test
    void failsJobWithoutRetryOnError() throws Exception {
        long postId = createPost();
        doThrow(new StackOverflowError()).when(pdfExtractProcess).extract(any());

        upload(postId, pdf(List.of("Page"), false));

        awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("FAILED"))
                .andExpect(jsonPath("$.data[0].attempt").value(1))
                .andExpect(jsonPath("$.data[0].error").value("처리 중 오류가 발생했습니다. 파일을 다시 올려주세요."));
    }

    @Test
    void doesNotOverwriteSucceededJobWithFailure() throws Exception {
        long postId = createPost();
        upload(postId, pdf(List.of("Page"), false));
        ResultActions jobs = awaitJobs(postId);
        long jobId = readNumber(jobs, "$.data[0].jobId");

        // 저장은 됐는데 응답만 끊기면 작업 처리가 실패를 기록하려 한다
        parseJobService.fail(new ParseTask(jobId, postId, readNumber(jobs, "$.data[0].fileId"), "key"), "실패");

        getJson("/api/posts/{id}/parse-jobs", postId).andExpect(jsonPath("$.data[0].state").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data[0].error").isEmpty());
    }

    /** 이 게시글의 작업 갱신 중 조건에 맞는 것을 DB에서 거부한다. */
    private void rejectJobUpdate(long postId, String condition) {
        jdbc.execute("create function reject_job_update() returns trigger language plpgsql as "
                + "$$ begin raise exception 'rejected'; end $$");
        jdbc.execute("create trigger reject_job_update before update on parse_jobs for each row when (new.post_id = "
                + postId + " and (" + condition + ")) execute function reject_job_update()");
    }

    private void allowJobUpdate() {
        jdbc.execute("drop function reject_job_update() cascade");
    }

    private ResultActions removeFile(long postId, long fileId) throws Exception {
        return deletePath("/api/posts/{postId}/files/{fileId}", postId, fileId);
    }

    private ResultActions retry(long postId, long jobId) throws Exception {
        return postJson("", "/api/posts/{postId}/parse-jobs/{jobId}/retry", postId, jobId);
    }

    private static byte[] encrypted() throws IOException {
        try (PDDocument document = document(List.of("Secret"), false)) {
            document.protect(new StandardProtectionPolicy("owner", "user", new AccessPermission()));
            return save(document);
        }
    }

    private static byte[] pdf(List<String> pages, boolean tableOnFirstPage) throws IOException {
        try (PDDocument document = document(pages, tableOnFirstPage)) {
            return save(document);
        }
    }

    private static byte[] save(PDDocument document) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        document.save(output);
        return output.toByteArray();
    }

    private static PDDocument document(List<String> pages, boolean tableOnFirstPage) throws IOException {
        PDDocument document = new PDDocument();
        for (int i = 0; i < pages.size(); i++) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                write(stream, pages.get(i), 60, 720);
                if (i == 0 && tableOnFirstPage) {
                    for (int line = 0; line < 3; line++) {
                        stream.moveTo(60, 600 - line * 30);
                        stream.lineTo(260, 600 - line * 30);
                        stream.moveTo(60 + line * 100, 600);
                        stream.lineTo(60 + line * 100, 540);
                    }
                    stream.stroke();
                    write(stream, "Type", 70, 580);
                    write(stream, "Days", 170, 580);
                    write(stream, "Annual", 70, 550);
                    write(stream, "15", 170, 550);
                }
            }
        }
        return document;
    }

    private static void write(PDPageContentStream stream, String text, float x, float y) throws IOException {
        stream.beginText();
        stream.setFont(PDType1Font.HELVETICA, 12);
        stream.newLineAtOffset(x, y);
        stream.showText(text);
        stream.endText();
    }
}
