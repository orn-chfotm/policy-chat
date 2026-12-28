package com.easypolicy.board.repository;

import com.easypolicy.board.domain.Board;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BoardRepository extends JpaRepository<Board, Long> {

    List<Board> findAllByOrderByIdAsc();

    List<Board> findByActivePostIdNotNull();
}
