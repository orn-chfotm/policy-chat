package com.easypolicy.post.repository;

import com.easypolicy.post.domain.PostFile;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostFileRepository extends JpaRepository<PostFile, Long> {

    List<PostFile> findByPostIdOrderByIdAsc(Long postId);

    Optional<PostFile> findByIdAndPostId(Long id, Long postId);

    int countByPostId(Long postId);

    boolean existsByStorageKey(String storageKey);

    // @Query: 게시글 삭제에서 글에 딸린 파일 기록을 한 번에 지우는 벌크 삭제. 행마다 delete를 보내지 않는다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PostFile e where e.postId = :postId")
    int deleteAllByPostId(@Param("postId") Long postId);
}
