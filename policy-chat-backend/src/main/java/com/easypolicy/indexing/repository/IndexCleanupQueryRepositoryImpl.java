package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.dto.CleanupTarget;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** DB 시각 계산과 upsert가 필요해 native query를 쓴다. */
@Repository
@RequiredArgsConstructor
public class IndexCleanupQueryRepositoryImpl implements IndexCleanupQueryRepository {

    private final EntityManager entityManager;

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
        entityManager.createNativeQuery("delete from index_cleanups where post_id = :postId")
                .setParameter("postId", postId)
                .executeUpdate();
    }
}
