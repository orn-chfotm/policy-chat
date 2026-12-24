package com.easypolicy.parsing.repository;

import com.easypolicy.parsing.domain.ParseJob;
import com.easypolicy.parsing.domain.ParseJobState;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParseJobRepository extends JpaRepository<ParseJob, Long> {

    List<ParseJob> findByPostIdOrderByIdAsc(Long postId);

    List<ParseJob> findByPostIdAndFileId(Long postId, Long fileId);

    Optional<ParseJob> findByIdAndPostId(Long id, Long postId);

    List<ParseJob> findByState(ParseJobState state);

    Optional<ParseJob> findFirstByStateOrderByIdAsc(ParseJobState state);

    boolean existsByPostIdAndStateIn(Long postId, Collection<ParseJobState> states);
}
