package com.easypolicy.board;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.ApiTest;
import com.easypolicy.board.service.BoardService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 검색 범위의 기준인 발행 글 id 조회. */
class BoardActivePostTest extends ApiTest {

    @Autowired
    BoardService boardService;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 발행_글이_있는_게시판의_글만_게시판_상태와_관계없이_돌려준다() throws Exception {
        jdbc.update("update boards set active_post_id = null");
        assertThat(boardService.getActivePostIds()).isEmpty();

        long active = createBoard();
        long activePost = post(active);
        post(active);
        long inactive = createBoard();
        long inactivePost = post(inactive);
        post(createBoard());
        jdbc.update("update boards set active_post_id = ? where board_id = ?", activePost, active);
        jdbc.update("update boards set active_post_id = ?, status = 'INACTIVE' where board_id = ?",
                inactivePost, inactive);

        assertThat(boardService.getActivePostIds()).containsExactlyInAnyOrder(activePost, inactivePost);
    }

    private long post(long boardId) throws Exception {
        return readNumber(postJson("{\"title\":\"생활 안내\"}", "/api/boards/{id}/posts", boardId), "$.data.id");
    }
}
