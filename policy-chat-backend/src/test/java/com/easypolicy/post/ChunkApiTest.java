package com.easypolicy.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChunkApiTest extends ApiTest {

    @Test
    void replacesTreeKeepingExistingIds() throws Exception {
        long postId = createPost();
        List<Integer> ids = read(saveChunks(postId, node("a", null, null, "CONTENT", "A", "") + ","
                + node("b", null, null, "CONTENT", "B", "") + "," + node("c", null, "a", "CONTENT", "C", ""),
                relation("a", "b", "REFERENCE")).andExpect(status().isOk()), "$.data.chunks[*].id");
        long a = ids.get(0);
        long c = ids.get(1);
        long b = ids.get(2);

        // a를 지우고, 그 자식이던 c를 b 아래로 옮기고, 새 청크를 c 앞에 넣는다
        var saved = saveChunks(postId, node("b", b, null, "CONTENT", "B2", "") + ","
                + node("n", null, "b", "EXCEPTION", "N", "") + "," + node("c", c, "b", "CONTENT", "C", ""),
                relation("c", "n", "EXCEPTION") + "," + relation("c", "b", "REFERENCE")).andExpect(status().isOk());

        List<Integer> after = read(saved, "$.data.chunks[*].id");
        assertThat(after).hasSize(3).doesNotContain((int) a);
        saved.andExpect(jsonPath("$.data.chunks[0].id").value(b))
                .andExpect(jsonPath("$.data.chunks[0].content").value("B2"))
                .andExpect(jsonPath("$.data.chunks[1].type").value("EXCEPTION"))
                .andExpect(jsonPath("$.data.chunks[1].sortOrder").value(0))
                .andExpect(jsonPath("$.data.chunks[2].id").value(c))
                .andExpect(jsonPath("$.data.chunks[2].parentId").value(b))
                .andExpect(jsonPath("$.data.chunks[2].sortOrder").value(1))
                .andExpect(jsonPath("$.data.relations.length()").value(2));
    }

    @Test
    void savesSameTreeAgainWithSameRelation() throws Exception {
        long postId = createPost();
        List<Integer> ids = read(saveChunks(postId, node("a", null, null, "CONTENT", "A", "") + ","
                + node("b", null, null, "CONTENT", "B", ""), relation("a", "b", "COMMON")), "$.data.chunks[*].id");
        saveChunks(postId, node("a", (long) ids.get(0), null, "CONTENT", "A", "") + ","
                + node("b", (long) ids.get(1), null, "CONTENT", "B", ""), relation("a", "b", "COMMON"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.relations.length()").value(1));
    }

    @Test
    void detectsConcurrentEdit() throws Exception {
        long postId = createPost();
        String opened = read(getJson("/api/posts/{id}/chunks", postId), "$.data.updatedAt");
        String saved = read(saveChunks(postId, opened, node("a", null, null, "CONTENT", "먼저", ""), "")
                .andExpect(status().isOk()), "$.data.updatedAt");

        saveChunks(postId, opened, node("b", null, null, "CONTENT", "나중", ""), "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_EDIT_CONFLICT"));
        getJson("/api/posts/{id}/chunks", postId).andExpect(jsonPath("$.data.chunks[0].content").value("먼저"));
        saveChunks(postId, saved, node("b", null, null, "CONTENT", "이어서", ""), "").andExpect(status().isOk());
    }

    @Test
    void rejectsInvalidTree() throws Exception {
        long postId = createPost();
        for (String nodes : List.of(
                node("a", null, "b", "CONTENT", "A", "") + "," + node("b", null, "a", "CONTENT", "B", ""),
                node("a", null, "a", "CONTENT", "A", ""),
                node("a", null, "none", "CONTENT", "A", ""),
                node("a", null, null, "CONTENT", "A", "") + "," + node("a", null, null, "CONTENT", "B", ""))) {
            saveChunks(postId, nodes, "").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CHUNK_INVALID_TREE"));
        }
    }

    @Test
    void rejectsChunkRelationAndSourceOutsidePost() throws Exception {
        long otherPostId = createPost();
        long otherChunk = readNumber(saveChunks(otherPostId, node("a", null, null, "CONTENT", "A", ""), ""),
                "$.data.chunks[0].id");
        long postId = createPost();
        saveChunks(postId, node("a", otherChunk, null, "CONTENT", "A", ""), "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHUNK_NOT_IN_POST"));
        String a = node("a", null, null, "CONTENT", "A", "");
        for (String relations : List.of(relation("a", "a", "COMMON"), relation("a", "x", "COMMON"))) {
            saveChunks(postId, a, relations).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CHUNK_INVALID_RELATION"));
        }
        saveChunks(postId, node("a", null, null, "CONTENT", "A", "{\"fileId\":0,\"pageStart\":1,\"pageEnd\":1}"), "")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHUNK_INVALID_SOURCE"));
        getJson("/api/posts/{id}/chunks", postId).andExpect(jsonPath("$.data.chunks").isEmpty());
        getJson("/api/posts/{id}/chunks", otherPostId).andExpect(jsonPath("$.data.chunks[0].content").value("A"));
    }

    @Test
    void validatesInput() throws Exception {
        long postId = createPost();
        saveChunks(postId, node("a", null, null, "GROUP", "본문", ""), "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].reason").value("그룹에는 본문을 넣을 수 없습니다. 유형을 바꿔주세요."));
        saveChunks(postId, "null", "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        saveChunks(postId, node("a", null, null, "CONTENT", "A", "{\"fileId\":1,\"pageStart\":2,\"pageEnd\":1}"), "")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        putJson("{\"chunks\":[],\"relations\":[]}", "/api/posts/{id}/chunks", postId)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details[0].field").value("updatedAt"));
        String chunk = "{\"key\":\"a\",\"type\":\"CONTENT\",\"title\":\"%s\",\"content\":\"\",\"sources\":[],"
                + "\"effectiveFrom\":\"2026-01-02\",\"effectiveTo\":\"%s\"}";
        saveChunks(postId, chunk.formatted("가".repeat(200), "2026-01-02"), "").andExpect(status().isOk());
        saveChunks(postId, chunk.formatted("가".repeat(201), "2026-01-02"), "").andExpect(status().isBadRequest());
        saveChunks(postId, chunk.formatted("가", "2026-01-01"), "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].reason").value("시행 종료일은 시작일보다 앞설 수 없습니다."));
        getJson("/api/posts/0/chunks").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
        putJson("{\"updatedAt\":\"2026-01-01T00:00:00Z\",\"chunks\":[],\"relations\":[]}",
                "/api/posts/{id}/chunks", 0).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_UPDATE_FAILED"))
                .andExpect(jsonPath("$.message").value("수정할 게시글이 없습니다. 이미 삭제되었을 수 있습니다."));
    }
}
