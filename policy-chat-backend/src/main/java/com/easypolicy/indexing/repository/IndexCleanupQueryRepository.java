package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.dto.CleanupTarget;
import java.time.Duration;
import java.util.List;

/** ES에서 지울 글의 기록({@code index_cleanups}). 시각은 DB의 {@code now()}로 계산하고 비교한다. */
public interface IndexCleanupQueryRepository {

    /** 지금부터 {@code delay} 뒤에 지울 대상으로 기록한다. 기록이 이미 있으면 시각을 바꾼다. */
    void schedule(Long boardId, Long postId, Duration delay);

    /** 때가 된 기록을 오래된 것부터 조회한다. */
    List<CleanupTarget> findDue();

    void delete(Long postId);
}
