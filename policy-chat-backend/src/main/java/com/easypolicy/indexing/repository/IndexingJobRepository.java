package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.domain.IndexingJob;
import com.easypolicy.indexing.domain.IndexingJobState;
import com.easypolicy.indexing.dto.IndexingJobTarget;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndexingJobRepository extends JpaRepository<IndexingJob, Long> {

    Optional<IndexingJobTarget> findTargetById(Long id);

    Optional<IndexingJob> findByPostIdAndIdempotencyKey(Long postId, String idempotencyKey);

    List<IndexingJob> findByPostIdOrderByIdDesc(Long postId);

    boolean existsByBoardIdAndStateIn(Long boardId, Collection<IndexingJobState> states);

    boolean existsByPostIdAndStateIn(Long postId, Collection<IndexingJobState> states);
}
