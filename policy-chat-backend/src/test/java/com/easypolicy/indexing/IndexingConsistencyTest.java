package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** 색인 테이블의 제약과 게시판 행 잠금. */
class IndexingConsistencyTest extends IndexingTestSupport {

    @Test
    void databaseAllowsOneActiveJobPerBoard() throws Exception {
        long boardId = createBoard();
        long first = createPostIn(boardId);
        long second = createPostIn(boardId);
        insertJob(boardId, first, "first", "QUEUED");

        for (String state : new String[] {"QUEUED", "RUNNING", "VERIFYING"}) {
            assertThatThrownBy(() -> insertJob(boardId, second, state, state))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        insertJob(boardId, second, "done", "SUCCESS");
        insertJob(boardId, second, "failed", "FAILED");
    }

    @Test
    void databaseRejectsForeignBoardAndDuplicateKey() throws Exception {
        long boardId = createBoard();
        long postId = createPostIn(boardId);
        long otherBoard = createBoard();

        assertThatThrownBy(() -> insertJob(otherBoard, postId, "key", "FAILED"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // V3(D-32)에서 index_cleanups는 posts를 참조하지 않고 boards만 참조한다
        assertThatThrownBy(() -> jdbc.update("insert into index_cleanups (post_id, board_id, due_at, created_at, "
                + "updated_at) values (?, ?, now(), now(), now())", postId, Long.MAX_VALUE))
                .isInstanceOf(DataIntegrityViolationException.class);
        insertJob(boardId, postId, "key", "FAILED");
        assertThatThrownBy(() -> insertJob(boardId, postId, "key", "FAILED"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void changingBoardStatusKeepsActivePostSetByAnotherTransaction() throws Exception {
        long boardId = createBoard();
        long postId = createPostIn(boardId);

        whileBoardLocked(boardId, () -> patchJson("{\"status\":\"INACTIVE\"}", "/api/boards/{id}", boardId),
                locked -> locked.update("update boards set active_post_id = ? where board_id = ?", postId, boardId))
                .andExpect(status().isOk());

        Map<String, Object> board = jdbc.queryForMap("select * from boards where board_id = ?", boardId);
        assertThat(board).containsEntry("status", "INACTIVE").containsEntry("active_post_id", postId);
    }
}
