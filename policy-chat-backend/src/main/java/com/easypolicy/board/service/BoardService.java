package com.easypolicy.board.service;

import com.easypolicy.board.code.BoardExceptionCode;
import com.easypolicy.board.domain.Board;
import com.easypolicy.board.dto.BoardCreateRequest;
import com.easypolicy.board.dto.BoardResponse;
import com.easypolicy.board.dto.BoardStatusRequest;
import com.easypolicy.board.repository.BoardQueryRepository;
import com.easypolicy.board.repository.BoardRepository;
import com.easypolicy.global.error.exception.ApplicationException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BoardService {

    private final BoardRepository boardRepository;
    private final BoardQueryRepository boardQueryRepository;

    /** 게시판을 {@code ACTIVE} 상태로 만든다. 발행 글은 없다. */
    @Transactional
    public BoardResponse create(BoardCreateRequest request) {
        return BoardResponse.from(boardRepository.save(request.toEntity()));
    }

    /**
     * 게시판 상태를 바꾼다. 게시글과 챗봇 검색에는 영향을 주지 않는다.
     *
     * @throws ApplicationException {@code BOARD_UPDATE_FAILED}: 수정할 게시판이 없을 때
     */
    @Transactional
    public BoardResponse changeStatus(Long boardId, BoardStatusRequest request) {
        Board board = findWithLock(boardId, BoardExceptionCode.BOARD_UPDATE_FAILED);
        board.changeStatus(request.status());
        return BoardResponse.from(board);
    }

    /**
     * 게시판 행을 호출자의 트랜잭션이 끝날 때까지 잠근다. 발행처럼 게시판별로 한 번에 하나만 해야 하는 일이 먼저 부른다.
     * 잠금 전에 읽어 둔 Entity는 갱신되지 않으므로, 잠금 뒤의 값이 필요한 것은 잠근 다음에 읽는다. 트랜잭션 없이 부를
     * 수 없다.
     *
     * @throws ApplicationException {@code BOARD_NOT_FOUND}: 게시판이 없을 때
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(Long boardId) {
        findWithLock(boardId);
    }

    /**
     * 게시판의 발행 글을 바꾼다. {@link #lock}을 부른 트랜잭션에서 쓴다.
     *
     * @throws ApplicationException {@code BOARD_NOT_FOUND}: 게시판이 없을 때
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void activate(Long boardId, Long postId) {
        findWithLock(boardId).activate(postId);
    }

    /** 모든 게시판을 만든 순서로 조회한다. */
    public List<BoardResponse> getAll() {
        return boardRepository.findAllByOrderByIdAsc().stream().map(BoardResponse::from).toList();
    }

    /** 발행 글이 있는 모든 게시판의 발행 글 id. 게시판 상태({@code INACTIVE})는 따지지 않는다. 없으면 빈 목록이다. */
    public List<Long> getActivePostIds() {
        return boardRepository.findByActivePostIdNotNull().stream().map(Board::getActivePostId).toList();
    }

    /**
     * 게시판 하나를 조회한다.
     *
     * @throws ApplicationException {@code BOARD_NOT_FOUND}: 게시판이 없을 때
     */
    public BoardResponse get(Long boardId) {
        return BoardResponse.from(find(boardId));
    }

    private Board findWithLock(Long boardId) {
        return findWithLock(boardId, BoardExceptionCode.BOARD_NOT_FOUND);
    }

    private Board findWithLock(Long boardId, BoardExceptionCode notFound) {
        return boardQueryRepository.findWithLock(boardId)
                .orElseThrow(() -> new ApplicationException(notFound));
    }

    private Board find(Long boardId) {
        return boardRepository.findById(boardId)
                .orElseThrow(() -> new ApplicationException(BoardExceptionCode.BOARD_NOT_FOUND));
    }
}
