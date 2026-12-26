package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.domain.IndexCleanup;
import org.springframework.data.jpa.repository.JpaRepository;

/** 정리 기록을 글 id(PK)로 지운다. 등록과 만기 조회는 {@link IndexCleanupQueryRepository}가 한다. */
public interface IndexCleanupRepository extends JpaRepository<IndexCleanup, Long> {

    // 임시 골격: 아직 deleteById로 지운다
    default int deleteByPostId(Long postId) {
        deleteById(postId);
        return 1;
    }
}
