package com.easypolicy.post.repository;

import com.easypolicy.post.domain.PostFile;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostFileRepository extends JpaRepository<PostFile, Long> {

    List<PostFile> findByPostIdOrderByIdAsc(Long postId);

    Optional<PostFile> findByIdAndPostId(Long id, Long postId);

    int countByPostId(Long postId);

    boolean existsByStorageKey(String storageKey);
}
