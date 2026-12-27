package com.easypolicy.parsing.repository;

import com.easypolicy.parsing.domain.ParseJob;
import com.easypolicy.parsing.domain.ParseJobState;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParseJobRepository extends JpaRepository<ParseJob, Long> {

    List<ParseJob> findByPostIdOrderByIdAsc(Long postId);

    List<ParseJob> findByPostIdAndFileId(Long postId, Long fileId);

    Optional<ParseJob> findByIdAndPostId(Long id, Long postId);

    List<ParseJob> findByState(ParseJobState state);

    Optional<ParseJob> findFirstByStateOrderByIdAsc(ParseJobState state);

    boolean existsByPostIdAndStateIn(Long postId, Collection<ParseJobState> states);

    // @Query: 게시글 삭제에서 글의 추출 Job을 한 번에 지우는 벌크 삭제
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ParseJob j where j.postId = :postId")
    int deleteAllByPostId(@Param("postId") Long postId);
}
