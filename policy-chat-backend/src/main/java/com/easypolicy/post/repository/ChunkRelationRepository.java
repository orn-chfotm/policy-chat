package com.easypolicy.post.repository;

import com.easypolicy.post.domain.ChunkRelation;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChunkRelationRepository extends JpaRepository<ChunkRelation, Long> {

    List<ChunkRelation> findByPostIdOrderByIdAsc(Long postId);
}
