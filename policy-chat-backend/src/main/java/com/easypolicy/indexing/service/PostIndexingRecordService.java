package com.easypolicy.indexing.service;

import com.easypolicy.indexing.domain.IndexingJobState;
import com.easypolicy.indexing.repository.IndexCleanupQueryRepository;
import com.easypolicy.indexing.repository.IndexingJobRepository;
import com.easypolicy.post.service.PostIndexingRecords;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 게시글 삭제가 쓰는 색인 기록 처리. 호출 순서와 잠금은 게시글 삭제 service가 정한다. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PostIndexingRecordService implements PostIndexingRecords {

    private static final List<IndexingJobState> IN_PROGRESS =
            List.of(IndexingJobState.QUEUED, IndexingJobState.RUNNING, IndexingJobState.VERIFYING);

    private final IndexingJobRepository indexingJobRepository;
    private final IndexCleanupQueryRepository indexCleanupQueryRepository;

    @Override
    public boolean isInProgress(Long postId) {
        return indexingJobRepository.existsByPostIdAndStateIn(postId, IN_PROGRESS);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean deleteAll(Long postId) {
        return indexingJobRepository.deleteAllByPostId(postId) > 0;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void scheduleCleanupIfAbsent(Long boardId, Long postId) {
        indexCleanupQueryRepository.scheduleNowIfAbsent(boardId, postId);
    }
}
