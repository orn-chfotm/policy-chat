package com.easypolicy.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

class PostApiTest extends ApiTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void createsDraftAndListsNewestFirst() throws Exception {
        long boardId = createBoard();
        long first = readNumber(postJson("{\"title\":\"첫 글\"}", "/api/boards/{id}/posts", boardId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT")), "$.data.id");
        long second = readNumber(postJson("{\"title\":\"둘째 글\"}", "/api/boards/{id}/posts", boardId), "$.data.id");

        getJson("/api/boards/{id}/posts", boardId).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activePostId").isEmpty())
                .andExpect(jsonPath("$.data.posts[0].id").value(second))
                .andExpect(jsonPath("$.data.posts[1].id").value(first));
        getJson("/api/posts/{id}", first).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.post.title").value("첫 글"))
                .andExpect(jsonPath("$.data.files").isEmpty());
    }

    @Test
    void rejectsUnknownBoardPostAndInvalidInput() throws Exception {
        postJson("{\"title\":\"글\"}", "/api/boards/0/posts").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOARD_NOT_FOUND"));
        getJson("/api/boards/0/posts").andExpect(status().isNotFound());
        getJson("/api/posts/0").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
        getJson("/api/posts/abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].reason").value("형식이 올바르지 않습니다."));
        long boardId = createBoard();
        postJson("{\"title\":\"%s\"}".formatted("가".repeat(200)), "/api/boards/{id}/posts", boardId)
                .andExpect(status().isCreated());
        postJson("{\"title\":\"%s\"}".formatted("가".repeat(201)), "/api/boards/{id}/posts", boardId)
                .andExpect(status().isBadRequest());
    }

    @Test
    void approvesOnceAndFreezesContent() throws Exception {
        long postId = createPost();
        approve(postId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_CONTENT_INCOMPLETE"));
        saveChunks(postId, node("a", null, null, "CONTENT", " ", ""), "").andExpect(status().isOk());
        approve(postId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_CONTENT_INCOMPLETE"));
        saveChunks(postId, node("g", null, null, "GROUP", "", "") + "," + node("a", null, "g", "CONTENT", "본문", ""), "")
                .andExpect(status().isOk());

        approve(postId).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.approvedAt").isNotEmpty());

        approve(postId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_DRAFT"));
        saveChunks(postId, "", "").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POST_NOT_DRAFT"));
        upload(postId, "%PDF-1.4".getBytes()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_DRAFT"));
    }

    @Test
    void renamesDraftAndRejectsStaleOrFrozenPost() throws Exception {
        long postId = createPost();
        saveChunks(postId, node("a", null, null, "CONTENT", "본문", ""), "").andExpect(status().isOk());
        String opened = read(getJson("/api/posts/{id}", postId), "$.data.post.updatedAt");

        String renamed = read(rename(postId, "  새 제목  ", opened).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("새 제목")), "$.data.updatedAt");

        // 열어 둔 편집기는 응답의 새 수정 시각으로 이어서 저장한다
        saveChunks(postId, opened, "", "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_EDIT_CONFLICT"));
        rename(postId, "늦은 제목", opened).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_EDIT_CONFLICT"));
        String saved = read(saveChunks(postId, renamed, node("a", null, null, "CONTENT", "본문", ""), "")
                .andExpect(status().isOk()), "$.data.updatedAt");

        rename(postId, " ", saved).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("title"));
        rename(postId, "가".repeat(201), saved).andExpect(status().isBadRequest());
        String longest = read(rename(postId, "가".repeat(200), saved).andExpect(status().isOk()), "$.data.updatedAt");
        rename(0, "제목", longest).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_UPDATE_FAILED"))
                .andExpect(jsonPath("$.message").value("수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다."));

        String approved = read(approve(postId), "$.data.updatedAt");
        rename(postId, "제목", approved).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_DRAFT"));
    }

    private ResultActions rename(long postId, String title, String updatedAt) throws Exception {
        return patchJson("{\"title\":\"%s\",\"updatedAt\":\"%s\"}".formatted(title, updatedAt), "/api/posts/{id}", postId);
    }

    @Test
    void approvesOnlyTheContentTheAdminSaw() throws Exception {
        long postId = createPost();
        saveChunks(postId, node("a", null, null, "CONTENT", "본문", ""), "").andExpect(status().isOk());
        String opened = read(getJson("/api/posts/{id}", postId), "$.data.post.updatedAt");
        saveChunks(postId, node("a", null, null, "CONTENT", "다른 관리자의 본문", ""), "").andExpect(status().isOk());

        approve(postId, opened).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_EDIT_CONFLICT"));
        for (String body : List.of("{}", "{\"updatedAt\":null}", "", "{\"updatedAt\":\"어제\"}")) {
            postJson(body, "/api/posts/{id}/approve", postId).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        mvc.perform(post("/api/posts/{id}/approve", postId)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        getJson("/api/posts/{id}", postId).andExpect(jsonPath("$.data.post.status").value("DRAFT"));

        approve(postId).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        // 이미 승인한 글은 수정 시각과 관계없이 작성 중이 아니라고 알린다
        approve(postId, opened).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_DRAFT"));
    }

    @Test
    void blocksApproveAndCopyWhileParsing() throws Exception {
        long postId = createPost();
        String beforeSave = read(getJson("/api/posts/{id}", postId), "$.data.post.updatedAt");
        saveChunks(postId, node("a", null, null, "CONTENT", "본문", ""), "").andExpect(status().isOk());
        CountDownLatch release = holdExtraction();
        try {
            upload(postId, "%PDF-1.4".getBytes()).andExpect(status().isAccepted());
            awaitRunning(postId);

            approve(postId).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("POST_PARSING_IN_PROGRESS"));
            // 수정 시각 검사가 추출 중 검사보다 먼저다
            approve(postId, beforeSave).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("POST_EDIT_CONFLICT"));
            postJson("", "/api/posts/{id}/copy", postId).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("POST_PARSING_IN_PROGRESS"));
        } finally {
            release.countDown();
        }
        awaitJobs(postId).andExpect(jsonPath("$.data[0].state").value("FAILED"));
        approve(postId).andExpect(status().isOk());
    }

    @Test
    void copiesWholePostWithNewIdsAndKeepsOriginal() throws Exception {
        long postId = createPost();
        Long fileId = insertFile(postId, "shared-key");
        String source = "{\"fileId\":%d,\"pageStart\":1,\"pageEnd\":2}".formatted(fileId);
        saveChunks(postId, node("g", null, null, "GROUP", "", "") + "," + node("a", null, "g", "CONTENT", "연차", source)
                + "," + node("c", null, "g", "COMMON_RULE", "공통 절차", ""), relation("a", "c", "COMMON"))
                .andExpect(status().isOk());
        approve(postId).andExpect(status().isOk());
        var original = getJson("/api/posts/{id}/chunks", postId);
        List<Integer> originalIds = read(original, "$.data.chunks[*].id");

        var copied = postJson("", "/api/posts/{id}/copy", postId).andExpect(status().isCreated());
        long copyId = readNumber(copied, "$.data.postId");
        List<Integer> copiedIds = read(copied, "$.data.chunkIds");

        assertThat(copiedIds).hasSize(3).doesNotContainAnyElementsOf(originalIds);
        var tree = getJson("/api/posts/{id}/chunks", copyId);
        List<Integer> ids = read(tree, "$.data.chunks[*].id");
        assertThat(ids).containsExactlyInAnyOrderElementsOf(copiedIds);
        long copiedFileId = readNumber(getJson("/api/posts/{id}", copyId)
                .andExpect(jsonPath("$.data.post.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.post.sourcePostId").value(postId))
                .andExpect(jsonPath("$.data.files[0].pageCount").value(2)), "$.data.files[0].id");
        assertThat(copiedFileId).isNotEqualTo(fileId);
        tree.andExpect(jsonPath("$.data.chunks[0].type").value("GROUP"))
                .andExpect(jsonPath("$.data.chunks[1].parentId").value(ids.get(0)))
                .andExpect(jsonPath("$.data.chunks[1].content").value("연차"))
                .andExpect(jsonPath("$.data.chunks[1].sources[0].fileId").value(copiedFileId))
                .andExpect(jsonPath("$.data.chunks[2].sources[0].sourceKind").value("MANUAL"))
                .andExpect(jsonPath("$.data.relations.length()").value(1))
                .andExpect(jsonPath("$.data.relations[0].sourceChunkId").value(ids.get(1)))
                .andExpect(jsonPath("$.data.relations[0].targetChunkId").value(ids.get(2)));

        // 복제한 글을 비워도 원본은 그대로다
        saveChunks(copyId, "", "").andExpect(status().isOk());
        assertThat(getJson("/api/posts/{id}/chunks", postId).andReturn().getResponse().getContentAsString())
                .isEqualTo(original.andReturn().getResponse().getContentAsString());
    }

    @Test
    void databaseAllowsOnePublishedPostPerBoardAndOwnActivePost() throws Exception {
        long boardId = createBoard();
        long first = readNumber(postJson("{\"title\":\"1\"}", "/api/boards/{id}/posts", boardId), "$.data.id");
        long second = readNumber(postJson("{\"title\":\"2\"}", "/api/boards/{id}/posts", boardId), "$.data.id");
        long other = createPost();
        jdbc.update("update posts set status = 'PUBLISHED' where post_id = ?", first);

        assertThatThrownBy(() -> jdbc.update("update posts set status = 'PUBLISHED' where post_id = ?", second))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update boards set active_post_id = ? where board_id = ?", other, boardId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Long insertFile(long postId, String storageKey) {
        return jdbc.queryForObject("insert into post_files (post_id, storage_key, original_name, mime, sha256, "
                + "page_count, created_at, updated_at) values (?, ?, 'a.pdf', 'application/pdf', ?, 2, now(), now()) "
                + "returning file_id", Long.class, postId, storageKey, "0".repeat(64));
    }
}
