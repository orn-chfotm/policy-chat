package com.easypolicy.post.repository;

import com.easypolicy.post.domain.PostChunkSource;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostChunkSourceRepository extends JpaRepository<PostChunkSource, Long> {

    List<PostChunkSource> findByPostIdOrderByIdAsc(Long postId);

    boolean existsByFileId(Long fileId);
}
