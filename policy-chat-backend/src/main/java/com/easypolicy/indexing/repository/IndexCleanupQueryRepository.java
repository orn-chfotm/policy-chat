package com.easypolicy.indexing.repository;

import com.easypolicy.indexing.dto.CleanupTarget;
import java.time.Duration;
import java.util.List;

/**
 * ES에서 지울 글의 기록({@code index_cleanups}). 등록 시각과 만기 비교는 DB의 {@code now()}로 해서 서버 시계와 무관하게
 * 맞추고, 삭제는 QueryDSL로 한다.
 */
public interface IndexCleanupQueryRepository {

    /** 지금부터 {@code delay} 뒤에 지울 대상으로 기록한다. 기록이 이미 있으면 시각을 바꾼다. */
    void schedule(Long boardId, Long postId, Duration delay);

    /** 때가 된 기록을 오래된 것부터 조회한다. */
    List<CleanupTarget> findDue();

    /** 글의 정리 기록을 지운다. 영속성 컨텍스트를 flush한 뒤 지우고 비운다. */
    void delete(Long postId);
}
