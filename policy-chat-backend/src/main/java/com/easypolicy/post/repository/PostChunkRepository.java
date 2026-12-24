package com.easypolicy.post.repository;

import com.easypolicy.post.domain.PostChunk;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostChunkRepository extends JpaRepository<PostChunk, Long> {

    List<PostChunk> findByPostIdOrderBySortOrderAscIdAsc(Long postId);
}
