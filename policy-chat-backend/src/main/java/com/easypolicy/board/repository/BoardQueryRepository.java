package com.easypolicy.board.repository;

import com.easypolicy.board.domain.Board;
import java.util.Optional;

public interface BoardQueryRepository {

    /** 게시판 행을 트랜잭션이 끝날 때까지 잠그고 읽는다. */
    Optional<Board> findWithLock(Long boardId);
}
