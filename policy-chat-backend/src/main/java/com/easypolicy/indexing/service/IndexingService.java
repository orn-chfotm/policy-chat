package com.easypolicy.indexing.service;

import com.easypolicy.ai.port.EmbeddingPort;
import com.easypolicy.board.service.BoardService;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.indexing.code.IndexingExceptionCode;
import com.easypolicy.indexing.domain.IndexingJob;
import com.easypolicy.indexing.domain.IndexingJobState;
import com.easypolicy.indexing.dto.IndexingJobResponse;
import com.easypolicy.indexing.dto.IndexingJobTarget;
import com.easypolicy.indexing.repository.IndexingJobRepository;
import com.easypolicy.post.service.ChunkService;
import com.easypolicy.post.service.PostService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 발행 요청과 색인 작업의 조회·재시도. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class IndexingService {

    private static final List<IndexingJobState> IN_PROGRESS =
            List.of(IndexingJobState.QUEUED, IndexingJobState.RUNNING, IndexingJobState.VERIFYING);

    private final IndexingJobRepository indexingJobRepository;
    private final BoardService boardService;
    private final PostService postService;
    private final ChunkService chunkService;
    private final EmbeddingPort embeddingPort;

    /**
     * 게시글의 전체 색인 작업을 만든다. 같은 글과 같은 키의 작업이 있으면 상태와 관계없이 그 작업을 돌려준다. 게시글과
     * 게시판은 바꾸지 않는다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때,
     *         {@code POST_NOT_PUBLISHABLE}: 승인했거나 보관한 글이 아닐 때,
     *         {@code INDEXING_JOB_IN_PROGRESS}: 같은 게시판에 진행 중인 작업이 있을 때
     */
    @Transactional
    public IndexingJobResponse publish(Long postId, String idempotencyKey) {
        // 잠금 전에는 Entity를 올리지 않는다. 올리면 잠금 뒤에도 옛 값을 읽는다
        Long boardId = postService.getBoardId(postId);
        boardService.lock(boardId);
        return indexingJobRepository.findByPostIdAndIdempotencyKey(postId, idempotencyKey)
                .map(IndexingJobResponse::from)
                .orElseGet(() -> create(boardId, postId, idempotencyKey));
    }

    /**
     * 색인 작업 하나를 조회한다.
     *
     * @throws ApplicationException {@code INDEXING_JOB_NOT_FOUND}: 작업이 없을 때
     */
    public IndexingJobResponse get(Long jobId) {
        return IndexingJobResponse.from(find(jobId));
    }

    /**
     * 게시글의 색인 작업을 최근 것부터 조회한다. 없으면 빈 목록이다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때
     */
    public List<IndexingJobResponse> getAll(Long postId) {
        postService.getBoardId(postId);
        return indexingJobRepository.findByPostIdOrderByIdDesc(postId).stream()
                .map(IndexingJobResponse::from)
                .toList();
    }

    /**
     * 실패한 색인 작업을 다시 대기시킨다.
     *
     * @throws ApplicationException {@code INDEXING_JOB_NOT_FOUND}: 작업이 없을 때,
     *         {@code INDEXING_JOB_NOT_FAILED}: 실패한 작업이 아닐 때,
     *         {@code POST_NOT_PUBLISHABLE}: 게시글이 승인했거나 보관한 글이 아닐 때,
     *         {@code INDEXING_JOB_IN_PROGRESS}: 같은 게시판에 진행 중인 작업이 있을 때
     */
    @Transactional
    public IndexingJobResponse retry(Long jobId) {
        IndexingJobTarget target = indexingJobRepository.findTargetById(jobId)
                .orElseThrow(() -> new ApplicationException(IndexingExceptionCode.INDEXING_JOB_NOT_FOUND));
        boardService.lock(target.boardId());
        IndexingJob job = find(jobId);
        job.requireFailed();
        postService.requirePublishable(target.postId());
        requireNoJobInProgress(target.boardId());
        job.retry();
        return IndexingJobResponse.from(job);
    }

    private IndexingJobResponse create(Long boardId, Long postId, String idempotencyKey) {
        postService.requirePublishable(postId);
        requireNoJobInProgress(boardId);
        return IndexingJobResponse.from(indexingJobRepository.save(IndexingJob.queued(boardId, postId,
                idempotencyKey, embeddingPort.modelProfile(), chunkService.countWithContent(postId))));
    }

    private void requireNoJobInProgress(Long boardId) {
        if (indexingJobRepository.existsByBoardIdAndStateIn(boardId, IN_PROGRESS)) {
            throw new ApplicationException(IndexingExceptionCode.INDEXING_JOB_IN_PROGRESS);
        }
    }

    private IndexingJob find(Long jobId) {
        return indexingJobRepository.findById(jobId)
                .orElseThrow(() -> new ApplicationException(IndexingExceptionCode.INDEXING_JOB_NOT_FOUND));
    }
}
