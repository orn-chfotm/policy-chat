package com.easypolicy.post.repository;

import com.easypolicy.post.domain.Post;
import com.easypolicy.post.dto.PostBoardId;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface PostRepository extends JpaRepository<Post, Long> {

    List<Post> findByBoardIdOrderByIdDesc(Long boardId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Post> findWithLockById(Long id);

    Optional<PostBoardId> findBoardIdById(Long id);
}
