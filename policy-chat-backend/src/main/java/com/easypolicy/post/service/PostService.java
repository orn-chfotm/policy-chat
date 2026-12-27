package com.easypolicy.post.service;

import com.easypolicy.board.service.BoardService;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.post.code.PostExceptionCode;
import com.easypolicy.post.domain.Post;
import com.easypolicy.post.dto.PostApproveRequest;
import com.easypolicy.post.dto.PostCopyResponse;
import com.easypolicy.post.dto.PostCreateRequest;
import com.easypolicy.post.dto.PostDetailResponse;
import com.easypolicy.post.dto.PostListResponse;
import com.easypolicy.post.dto.PostResponse;
import com.easypolicy.post.dto.PostTitleRequest;
import com.easypolicy.post.repository.PostRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PostService {

    private final PostRepository postRepository;
    private final PostFileService postFileService;
    private final ChunkService chunkService;
    private final BoardService boardService;
    private final ParsingStatusChecker parsingStatusChecker;
    private final ParsingJobEraser parsingJobEraser;
    private final PostIndexingRecords postIndexingRecords;

    /**
     * 파일과 청크가 없는 {@code DRAFT} 게시글을 만든다.
     *
     * @throws ApplicationException {@code BOARD_NOT_FOUND}: 게시판이 없을 때
     */
    @Transactional
    public PostResponse create(Long boardId, PostCreateRequest request) {
        boardService.get(boardId);
        return PostResponse.from(postRepository.save(request.toEntity(boardId)));
    }

    /**
     * 게시판의 모든 게시글을 최근에 만든 순서로 조회한다.
     *
     * @throws ApplicationException {@code BOARD_NOT_FOUND}: 게시판이 없을 때
     */
    public PostListResponse getAll(Long boardId) {
        Long activePostId = boardService.get(boardId).activePostId();
        return new PostListResponse(activePostId,
                postRepository.findByBoardIdOrderByIdDesc(boardId).stream().map(PostResponse::from).toList());
    }

    /**
     * 게시글과 올린 파일을 조회한다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때
     */
    public PostDetailResponse get(Long postId) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND));
        return new PostDetailResponse(PostResponse.from(post), postFileService.getAll(postId));
    }

    /**
     * 게시글이 속한 게시판 id를 조회한다. 게시글 Entity를 영속성 컨텍스트에 올리지 않아, 게시판 행을 잠그기 전에 써도
     * 잠금 뒤의 조회가 최신 값을 읽는다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때
     */
    public Long getBoardId(Long postId) {
        return postRepository.findBoardIdById(postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND))
                .boardId();
    }

    /**
     * 발행할 수 있는 글인지 검사한다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때,
     *         {@code POST_NOT_PUBLISHABLE}: 승인했거나 보관한 글이 아닐 때
     */
    public void requirePublishable(Long postId) {
        postRepository.findById(postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND))
                .requirePublishable();
    }

    /**
     * 게시글을 발행 상태로 바꾸고 이전 발행 글을 과거 글로 바꾼다. 게시판 행을 잠근 발행 전환 트랜잭션에서만 쓴다.
     * 게시판별 발행 글 1개 제약이 바로 검사되므로 이전 글을 먼저 DB에 반영한다.
     *
     * @param previousPostId 지금 발행 중인 글. 없으면 null
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없거나 그 게시판의 글이 아닐 때,
     *         {@code POST_NOT_PUBLISHABLE}: 승인했거나 보관한 글이 아닐 때
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(Long boardId, Long postId, Long previousPostId) {
        Post post = postRepository.findById(postId)
                .filter(found -> found.getBoardId().equals(boardId))
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND));
        post.requirePublishable();
        if (previousPostId != null) {
            postRepository.findById(previousPostId)
                    .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND))
                    .archive();
            postRepository.flush();
        }
        post.publish(Instant.now());
    }

    /**
     * 게시글 제목을 바꾼다.
     *
     * @throws ApplicationException {@code POST_UPDATE_FAILED}: 수정할 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때,
     *         {@code POST_EDIT_CONFLICT}: 조회한 뒤에 글이 바뀌었을 때
     */
    @Transactional
    public PostResponse rename(Long postId, PostTitleRequest request) {
        Post post = lock(postId, PostExceptionCode.POST_UPDATE_FAILED);
        post.requireDraft();
        post.requireUnchangedSince(request.updatedAt());
        post.rename(request.title());
        return PostResponse.from(postRepository.saveAndFlush(post));
    }

    /**
     * 글 전체를 같은 게시판의 새 {@code DRAFT}로 복제한다. 청크 id를 새로 발급하고 부모·연관·출처를 새 id로 다시 연결한다.
     * 원본은 바꾸지 않는다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 원본이 없을 때,
     *         {@code POST_PARSING_IN_PROGRESS}: 원본의 텍스트 추출이 끝나지 않았을 때
     */
    @Transactional
    public PostCopyResponse copy(Long postId) {
        Post source = lock(postId);
        requireParsingDone(postId);
        Long newPostId = postRepository.save(source.copy()).getId();
        Map<Long, Long> fileIds = postFileService.copyAll(postId, newPostId);
        return new PostCopyResponse(newPostId, chunkService.copyAll(postId, newPostId, fileIds));
    }

    /**
     * 검수를 마친 게시글의 내용을 동결한다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때,
     *         {@code POST_EDIT_CONFLICT}: 조회한 뒤에 글이 바뀌었을 때,
     *         {@code POST_PARSING_IN_PROGRESS}: 텍스트 추출이 끝나지 않았을 때,
     *         {@code POST_CONTENT_INCOMPLETE}: 본문이 있는 청크가 없거나 {@code GROUP}이 아닌 청크의 본문이 비었을 때
     */
    @Transactional
    public PostResponse approve(Long postId, PostApproveRequest request) {
        Post post = lock(postId);
        post.requireDraft();
        post.requireUnchangedSince(request.updatedAt());
        requireParsingDone(postId);
        chunkService.requireComplete(postId);
        post.approve(Instant.now());
        return PostResponse.from(postRepository.saveAndFlush(post));
    }

    /**
     * 게시글과 딸린 행을 모두 지운다. 게시판 → 색인 Job → 게시글 → 추출 Job 순서로 잠그고 확인한다. 이 글을 복제한 글은
     * 남기고 {@code source_post_id}만 DB가 비운다. 정리 기록은 색인 Job이 있던 글에만 만든다.
     *
     * @return 커밋 뒤 저장소에서 지울 원본 파일 위치. 다른 글이 같은 원본을 쓰면 제외한다
     * @throws ApplicationException {@code POST_DELETE_FAILED}: 게시글이 없을 때,
     *         {@code POST_PUBLISHED_NOT_DELETABLE}: 발행 중인 글일 때,
     *         {@code POST_INDEXING_IN_PROGRESS}: 이 글의 색인 Job이 진행 중일 때,
     *         {@code POST_PARSING_IN_PROGRESS}: 텍스트 추출이 끝나지 않았을 때
     */
    @Transactional
    public List<String> delete(Long postId) {
        // 잠금 전에는 Entity를 올리지 않는다. 올리면 잠금 뒤에도 옛 값을 읽는다
        Long boardId = postRepository.findBoardIdById(postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_DELETE_FAILED))
                .boardId();
        boardService.lock(boardId);
        if (postId.equals(boardService.get(boardId).activePostId())) {
            throw new ApplicationException(PostExceptionCode.POST_PUBLISHED_NOT_DELETABLE);
        }
        if (postIndexingRecords.isInProgress(postId)) {
            throw new ApplicationException(PostExceptionCode.POST_INDEXING_IN_PROGRESS);
        }
        boolean hadIndexingJob = postIndexingRecords.deleteAll(postId);
        lock(postId, PostExceptionCode.POST_DELETE_FAILED);
        requireParsingDone(postId);
        parsingJobEraser.deleteAll(postId);
        chunkService.deleteAll(postId);
        List<String> storageKeys = postFileService.deleteAll(postId);
        postRepository.deleteById(postId);
        postRepository.flush();
        if (hadIndexingJob) {
            postIndexingRecords.scheduleCleanupIfAbsent(boardId, postId);
        }
        return storageKeys;
    }

    private Post lock(Long postId) {
        return lock(postId, PostExceptionCode.POST_NOT_FOUND);
    }

    private Post lock(Long postId, PostExceptionCode notFound) {
        return postRepository.findWithLockById(postId)
                .orElseThrow(() -> new ApplicationException(notFound));
    }

    private void requireParsingDone(Long postId) {
        if (parsingStatusChecker.isInProgress(postId)) {
            throw new ApplicationException(PostExceptionCode.POST_PARSING_IN_PROGRESS);
        }
    }
}
