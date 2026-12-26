package com.easypolicy.board.repository;

import static com.easypolicy.board.domain.QBoard.board;

import com.easypolicy.board.domain.Board;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class BoardQueryRepositoryImpl implements BoardQueryRepository {

    private final JPAQueryFactory queryFactory;

    public BoardQueryRepositoryImpl(EntityManager entityManager) {
        this.queryFactory = new JPAQueryFactory(entityManager);
    }

    @Override
    public Optional<Board> findWithLock(Long boardId) {
        return Optional.ofNullable(queryFactory.selectFrom(board)
                .where(board.id.eq(boardId))
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .fetchOne());
    }
}
