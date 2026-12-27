package com.easypolicy.post.repository;

import com.easypolicy.post.domain.ChunkRelation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChunkRelationRepository extends JpaRepository<ChunkRelation, Long> {

    List<ChunkRelation> findByPostIdOrderByIdAsc(Long postId);

    // @Query: 게시글 삭제에서 글에 딸린 연관을 한 번에 지우는 벌크 삭제. 행마다 delete를 보내지 않는다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ChunkRelation e where e.postId = :postId")
    int deleteAllByPostId(@Param("postId") Long postId);
}
