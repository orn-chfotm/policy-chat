package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.domain.IndexingJobState;
import com.easypolicy.indexing.dto.ClaimableJob;
import com.easypolicy.indexing.dto.ClaimedJob;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** {@code SKIP LOCKED}와 DB 시각 계산이 필요해 native query를 쓴다. */
@Repository
@RequiredArgsConstructor
public class IndexingJobQueryRepositoryImpl implements IndexingJobQueryRepository {

    private static final String OWNED =
            " where job_id = :jobId and owner = :owner and fence = :fence and state in ('RUNNING', 'VERIFYING')";

    private final EntityManager entityManager;

    @Override
    public Optional<ClaimableJob> lockNextClaimable() {
        List<?> rows = entityManager.createNativeQuery("""
                        select job_id, board_id, post_id, attempt, fence, model_profile from indexing_jobs
                        where state = 'QUEUED' or (state in ('RUNNING', 'VERIFYING') and lease_until < now())
                        order by job_id limit 1 for update skip locked""")
                .getResultList();
        return rows.stream().findFirst().map(row -> {
            Object[] columns = (Object[]) row;
            return new ClaimableJob(((Number) columns[0]).longValue(), ((Number) columns[1]).longValue(),
                    ((Number) columns[2]).longValue(), ((Number) columns[3]).intValue(),
                    ((Number) columns[4]).longValue(), (String) columns[5]);
        });
    }

    @Override
    public void start(Long jobId, String owner, Duration lease) {
        entityManager.createNativeQuery("""
                        update indexing_jobs set state = 'RUNNING', attempt = attempt + 1, fence = fence + 1,
                            owner = :owner, lease_until = now() + :millis * interval '1 millisecond',
                            processed = 0, error = null, updated_at = now()
                        where job_id = :jobId""")
                .setParameter("jobId", jobId)
                .setParameter("owner", owner)
                .setParameter("millis", lease.toMillis())
                .executeUpdate();
    }

    @Override
    public boolean lockOwned(ClaimedJob job) {
        return !owned("select job_id from indexing_jobs" + OWNED + " for update", job).getResultList().isEmpty();
    }

    @Override
    public boolean extendLease(ClaimedJob job, Duration lease) {
        return owned("update indexing_jobs set lease_until = now() + :millis * interval '1 millisecond', "
                + "updated_at = now()" + OWNED, job)
                .setParameter("millis", lease.toMillis())
                .executeUpdate() == 1;
    }

    @Override
    public boolean updateProcessed(ClaimedJob job, int processed) {
        return owned("update indexing_jobs set processed = :processed, updated_at = now()" + OWNED, job)
                .setParameter("processed", processed)
                .executeUpdate() == 1;
    }

    @Override
    public boolean changeState(ClaimedJob job, IndexingJobState state) {
        return owned("update indexing_jobs set state = :state, updated_at = now()" + OWNED, job)
                .setParameter("state", state.name())
                .executeUpdate() == 1;
    }

    @Override
    public boolean fail(ClaimedJob job, String error) {
        return owned("update indexing_jobs set state = 'FAILED', error = :error, updated_at = now()" + OWNED, job)
                .setParameter("error", error)
                .executeUpdate() == 1;
    }

    @Override
    public void failExhausted(Long jobId, String error) {
        entityManager.createNativeQuery("update indexing_jobs set state = 'FAILED', error = :error, "
                        + "updated_at = now() where job_id = :jobId")
                .setParameter("jobId", jobId)
                .setParameter("error", error)
                .executeUpdate();
    }

    private Query owned(String sql, ClaimedJob job) {
        return entityManager.createNativeQuery(sql)
                .setParameter("jobId", job.jobId())
                .setParameter("owner", job.owner())
                .setParameter("fence", job.fence());
    }
}
