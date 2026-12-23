package com.easypolicy.board.service;

import com.easypolicy.board.code.BoardExceptionCode;
import com.easypolicy.board.dto.BoardCreateRequest;
import com.easypolicy.board.dto.BoardResponse;
import com.easypolicy.board.repository.BoardRepository;
import com.easypolicy.global.error.exception.ApplicationException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BoardService {

    private final BoardRepository boardRepository;

    /** 게시판을 {@code ACTIVE} 상태로 만든다. 발행 글은 없다. */
    @Transactional
    public BoardResponse create(BoardCreateRequest request) {
        return BoardResponse.from(boardRepository.save(request.toEntity()));
    }

    /** 모든 게시판을 만든 순서로 조회한다. */
    public List<BoardResponse> getAll() {
        return boardRepository.findAllByOrderByIdAsc().stream().map(BoardResponse::from).toList();
    }

    /**
     * 게시판 하나를 조회한다.
     *
     * @throws ApplicationException {@code BOARD_NOT_FOUND}: 게시판이 없을 때
     */
    public BoardResponse get(Long boardId) {
        return boardRepository.findById(boardId)
                .map(BoardResponse::from)
                .orElseThrow(() -> new ApplicationException(BoardExceptionCode.BOARD_NOT_FOUND));
    }
}
