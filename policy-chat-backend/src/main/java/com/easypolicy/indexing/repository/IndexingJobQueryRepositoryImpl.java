package com.easypolicy.indexing.repository;

import static com.easypolicy.indexing.domain.QIndexingJob.indexingJob;

import com.easypolicy.indexing.domain.IndexingJobState;
import com.easypolicy.indexing.dto.ClaimableJob;
import com.easypolicy.indexing.dto.ClaimedJob;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class IndexingJobQueryRepositoryImpl implements IndexingJobQueryRepository {

    private final EntityManager entityManager;
    private final JPAQueryFactory queryFactory;

    public IndexingJobQueryRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
        this.queryFactory = new JPAQueryFactory(entityManager);
    }

    /** {@code FOR UPDATE SKIP LOCKED}와 만료 비교의 DB 시계({@code now()})가 JPQL에 없어 native query를 쓴다. */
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

    /** lease를 만료 비교와 같은 DB 시계({@code now() + interval})로 계산해야 해서 native query를 쓴다. */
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
        // Entity를 올리지 않도록 id만 조회한다. 이후 벌크 update와 1차 캐시가 어긋나지 않는다
        Long lockedId = queryFactory.select(indexingJob.id)
                .from(indexingJob)
                .where(owned(job))
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .fetchOne();
        return lockedId != null;
    }

    /** lease를 만료 비교와 같은 DB 시계({@code now() + interval})로 계산해야 해서 native query를 쓴다. */
    @Override
    public boolean extendLease(ClaimedJob job, Duration lease) {
        return entityManager.createNativeQuery("""
                        update indexing_jobs set lease_until = now() + :millis * interval '1 millisecond',
                            updated_at = now()
                        where job_id = :jobId and owner = :owner and fence = :fence
                            and state in ('RUNNING', 'VERIFYING')""")
                .setParameter("millis", lease.toMillis())
                .setParameter("jobId", job.jobId())
                .setParameter("owner", job.owner())
                .setParameter("fence", job.fence())
                .executeUpdate() == 1;
    }

    @Override
    public boolean updateProcessed(ClaimedJob job, int processed) {
        entityManager.flush();
        long changed = queryFactory.update(indexingJob)
                .set(indexingJob.processed, processed)
                .set(indexingJob.updatedAt, now())
                .where(owned(job))
                .execute();
        entityManager.clear();
        return changed == 1;
    }

    @Override
    public boolean changeState(ClaimedJob job, IndexingJobState state) {
        entityManager.flush();
        long changed = queryFactory.update(indexingJob)
                .set(indexingJob.state, state)
                .set(indexingJob.updatedAt, now())
                .where(owned(job))
                .execute();
        entityManager.clear();
        return changed == 1;
    }

    @Override
    public boolean fail(ClaimedJob job, String error) {
        entityManager.flush();
        long changed = queryFactory.update(indexingJob)
                .set(indexingJob.state, IndexingJobState.FAILED)
                .set(indexingJob.error, error)
                .set(indexingJob.updatedAt, now())
                .where(owned(job))
                .execute();
        entityManager.clear();
        return changed == 1;
    }

    @Override
    public void failExhausted(Long jobId, String error) {
        entityManager.flush();
        queryFactory.update(indexingJob)
                .set(indexingJob.state, IndexingJobState.FAILED)
                .set(indexingJob.error, error)
                .set(indexingJob.updatedAt, now())
                .where(indexingJob.id.eq(jobId))
                .execute();
        entityManager.clear();
    }

    /** 진행 중이고 owner·fence가 같은 작업 */
    private BooleanExpression owned(ClaimedJob job) {
        return indexingJob.id.eq(job.jobId())
                .and(indexingJob.owner.eq(job.owner()))
                .and(indexingJob.fence.eq(job.fence()))
                .and(indexingJob.state.in(IndexingJobState.RUNNING, IndexingJobState.VERIFYING));
    }

    /** 수정 시각. 감사 시각과 같게 PostgreSQL 정밀도(마이크로초)로 자른다. */
    private Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
