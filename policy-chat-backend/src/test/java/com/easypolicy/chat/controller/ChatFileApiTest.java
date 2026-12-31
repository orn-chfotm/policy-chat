package com.easypolicy.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import com.easypolicy.board.service.BoardService;
import com.easypolicy.post.service.PostService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** 채팅용 원본 파일. 색인 없이 발행 전환만 실행해 실제 PostgreSQL과 저장소로 확인한다. */
class ChatFileApiTest extends ApiTest {

    private static final String NOT_FOUND = """
            {"code":"CHAT_FILE_NOT_FOUND","message":"파일을 찾을 수 없습니다. 규정이 바뀌었을 수 있습니다.","details":[]}""";

    @Autowired
    private PostService postService;

    @Autowired
    private BoardService boardService;

    @Autowired
    private TransactionTemplate transaction;

    private record Uploaded(long boardId, long postId, long fileId, byte[] pdf) {
    }

    @Test
    void opensFileOfActivePostInline() throws Exception {
        Uploaded post = uploaded(createBoard());
        publish(post, null);

        chatFile(post.postId(), post.fileId())
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(post.pdf()))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void keepsOpeningFileWhenBoardIsInactive() throws Exception {
        Uploaded post = uploaded(createBoard());
        publish(post, null);
        patchJson("{\"status\":\"INACTIVE\"}", "/api/boards/{id}", post.boardId()).andExpect(status().isOk());

        chatFile(post.postId(), post.fileId()).andExpect(status().isOk());
    }

    @Test
    void hidesUnpublishedPostsWithTheSameResponse() throws Exception {
        Uploaded draft = uploaded(createBoard());
        Uploaded approved = uploaded(createBoard());
        approve(approved.postId()).andExpect(status().isOk());

        assertNotFound(draft.postId(), draft.fileId());
        assertNotFound(approved.postId(), approved.fileId());
        // 관리자용 파일은 발행하지 않은 글도 그대로 연다
        getJson("/api/posts/{postId}/files/{fileId}", draft.postId(), draft.fileId()).andExpect(status().isOk());
    }

    @Test
    void closesFileOfPreviousPostOnceAnotherPostIsPublished() throws Exception {
        long boardId = createBoard();
        Uploaded previous = uploaded(boardId);
        publish(previous, null);
        chatFile(previous.postId(), previous.fileId()).andExpect(status().isOk());

        Uploaded next = uploaded(boardId);
        publish(next, previous.postId());

        assertNotFound(previous.postId(), previous.fileId());
        chatFile(next.postId(), next.fileId()).andExpect(status().isOk());
        getJson("/api/posts/{postId}/files/{fileId}", previous.postId(), previous.fileId()).andExpect(status().isOk());
    }

    @Test
    void hidesMissingPostsAndFilesOfOtherPostsWithTheSameResponse() throws Exception {
        Uploaded active = uploaded(createBoard());
        publish(active, null);
        Uploaded otherActive = uploaded(createBoard());
        publish(otherActive, null);
        Uploaded draft = uploaded(createBoard());

        assertNotFound(active.postId(), draft.fileId());
        assertNotFound(active.postId(), otherActive.fileId());
        assertNotFound(active.postId(), 0);
        assertNotFound(0, active.fileId());
        getJson("/api/chat/posts/abc/files/1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    private void assertNotFound(long postId, long fileId) throws Exception {
        var response = chatFile(postId, fileId).andExpect(status().isNotFound()).andReturn().getResponse();
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(NOT_FOUND);
        assertThat(response.getContentType()).isEqualTo("application/json");
        assertThat(response.getHeader("Content-Disposition")).isNull();
    }

    private ResultActions chatFile(long postId, long fileId) throws Exception {
        return getJson("/api/chat/posts/{postId}/files/{fileId}", postId, fileId);
    }

    private Uploaded uploaded(long boardId) throws Exception {
        long postId = readNumber(postJson("{\"title\":\"복지규정\"}", "/api/boards/{id}/posts", boardId), "$.data.id");
        byte[] pdf = pdf("Leave policy " + postId);
        long fileId = readNumber(upload(postId, pdf).andExpect(status().isAccepted()), "$.data[0].fileId");
        awaitJobs(postId);
        return new Uploaded(boardId, postId, fileId, pdf);
    }

    /** 색인을 빼고 발행 전환 트랜잭션만 실행한다. */
    private void publish(Uploaded post, Long previousPostId) throws Exception {
        approve(post.postId()).andExpect(status().isOk());
        transaction.executeWithoutResult(status -> {
            boardService.lock(post.boardId());
            postService.publish(post.boardId(), post.postId(), previousPostId);
            boardService.activate(post.boardId(), post.postId());
        });
    }

    private static byte[] pdf(String text) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(PDType1Font.HELVETICA, 12);
                stream.newLineAtOffset(72, 700);
                stream.showText(text);
                stream.endText();
            }
            document.save(out);
            return out.toByteArray();
        }
    }
}
