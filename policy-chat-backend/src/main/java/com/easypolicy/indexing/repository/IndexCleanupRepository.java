package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.domain.IndexCleanup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 정리 기록을 글 id(PK)로 지운다. 등록과 만기 조회는 {@link IndexCleanupQueryRepository}가 한다. */
public interface IndexCleanupRepository extends JpaRepository<IndexCleanup, Long> {

    // @Query: 발행 전환과 정리 Worker가 같은 정리 기록을 동시에 지울 수 있어 멱등 삭제로 쓴다. 없으면 0건
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from IndexCleanup c where c.postId = :postId")
    int deleteByPostId(@Param("postId") Long postId);
}
