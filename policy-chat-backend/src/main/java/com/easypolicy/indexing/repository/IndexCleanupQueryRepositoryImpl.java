package com.easypolicy.indexing.repository;

import static com.easypolicy.indexing.domain.QIndexCleanup.indexCleanup;

import com.easypolicy.indexing.dto.CleanupTarget;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class IndexCleanupQueryRepositoryImpl implements IndexCleanupQueryRepository {

    private final EntityManager entityManager;
    private final JPAQueryFactory queryFactory;

    public IndexCleanupQueryRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
        this.queryFactory = new JPAQueryFactory(entityManager);
    }

    /** upsert({@code ON CONFLICT})와 DB 시계 계산이 JPQL로 표현되지 않아 native query를 쓴다. */
    @Override
    public void schedule(Long boardId, Long postId, Duration delay) {
        entityManager.createNativeQuery("""
                        insert into index_cleanups (post_id, board_id, due_at, created_at, updated_at)
                        values (:postId, :boardId, now() + :millis * interval '1 millisecond', now(), now())
                        on conflict (post_id) do update set due_at = excluded.due_at, updated_at = now()""")
                .setParameter("postId", postId)
                .setParameter("boardId", boardId)
                .setParameter("millis", delay.toMillis())
                .executeUpdate();
    }

    /** 만기 비교를 {@code schedule}이 쓴 DB 시계와 같은 {@code now()}로 해야 해서 native query를 쓴다. */
    @Override
    public List<CleanupTarget> findDue() {
        List<?> rows = entityManager.createNativeQuery(
                        "select board_id, post_id from index_cleanups where due_at <= now() order by due_at, post_id")
                .getResultList();
        return rows.stream().map(row -> {
            Object[] columns = (Object[]) row;
            return new CleanupTarget(((Number) columns[0]).longValue(), ((Number) columns[1]).longValue());
        }).toList();
    }

    @Override
    public void delete(Long postId) {
        entityManager.flush();
        queryFactory.delete(indexCleanup)
                .where(indexCleanup.postId.eq(postId))
                .execute();
        entityManager.clear();
    }
}
