package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.domain.IndexingJob;
import com.easypolicy.indexing.domain.IndexingJobState;
import com.easypolicy.indexing.dto.IndexingJobTarget;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IndexingJobRepository extends JpaRepository<IndexingJob, Long> {

    Optional<IndexingJobTarget> findTargetById(Long id);

    Optional<IndexingJob> findByPostIdAndIdempotencyKey(Long postId, String idempotencyKey);

    List<IndexingJob> findByPostIdOrderByIdDesc(Long postId);

    boolean existsByBoardIdAndStateIn(Long boardId, Collection<IndexingJobState> states);

    boolean existsByPostIdAndStateIn(Long postId, Collection<IndexingJobState> states);

    // @Query: 게시글 삭제에서 글의 색인 Job을 한 번에 지우는 벌크 삭제. 지운 행 수로 Job이 있었는지 안다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from IndexingJob j where j.postId = :postId")
    int deleteAllByPostId(@Param("postId") Long postId);
}
