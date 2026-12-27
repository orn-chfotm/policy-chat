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

    // PESSIMISTIC_WRITE는 PostgreSQL에서 for no key update로 나가 다른 테이블 insert의 FK KEY SHARE와 충돌하지 않으므로,
    // 삭제(게시판 잠금 → 글 잠금)와 복제(글 잠금 → 새 글 insert)가 교착하지 않는다. 잠금 모드·방언을 바꾸면 이 전제를 다시 확인한다.
    @Override
    public Optional<Board> findWithLock(Long boardId) {
        return Optional.ofNullable(queryFactory.selectFrom(board)
                .where(board.id.eq(boardId))
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .fetchOne());
    }
}
