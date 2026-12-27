package com.easypolicy.post.service;

import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.post.code.PostExceptionCode;
import com.easypolicy.post.domain.PostFile;
import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.dto.PostFileResponse;
import com.easypolicy.post.repository.PostChunkSourceRepository;
import com.easypolicy.post.repository.PostFileRepository;
import com.easypolicy.post.repository.PostRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PostFileService {

    private final PostRepository postRepository;
    private final PostFileRepository postFileRepository;
    private final PostChunkSourceRepository postChunkSourceRepository;
    private final int maxFilesPerPost;

    public PostFileService(PostRepository postRepository, PostFileRepository postFileRepository,
            PostChunkSourceRepository postChunkSourceRepository,
            @Value("${easy-policy.storage.max-files-per-post}") int maxFilesPerPost) {
        this.postRepository = postRepository;
        this.postFileRepository = postFileRepository;
        this.postChunkSourceRepository = postChunkSourceRepository;
        this.maxFilesPerPost = maxFilesPerPost;
    }

    /** 게시글의 파일을 올린 순서로 조회한다. 게시글이 없으면 빈 목록이다. */
    public List<PostFileResponse> getAll(Long postId) {
        return postFileRepository.findByPostIdOrderByIdAsc(postId).stream().map(PostFileResponse::from).toList();
    }

    /**
     * 저장소의 파일 정보를 조회한다.
     *
     * @throws ApplicationException {@code POST_FILE_NOT_FOUND}: 이 게시글의 파일이 아닐 때
     */
    public StoredFile getStored(Long postId, Long fileId) {
        PostFile file = find(postId, fileId);
        return new StoredFile(file.getStorageKey(), file.getOriginalName(), file.getMime(), file.getSha256());
    }

    /**
     * 저장소에 넣은 파일을 게시글에 등록하고 파일 id를 같은 순서로 반환한다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때,
     *         {@code POST_FILE_COUNT_EXCEEDED}: 게시글의 파일 수 제한을 넘을 때
     */
    @Transactional
    public List<Long> register(Long postId, List<StoredFile> files) {
        lockDraft(postId);
        if (postFileRepository.countByPostId(postId) + files.size() > maxFilesPerPost) {
            throw new ApplicationException(PostExceptionCode.POST_FILE_COUNT_EXCEEDED);
        }
        return postFileRepository.saveAll(files.stream().map(file -> PostFile.of(postId, file)).toList()).stream()
                .map(PostFile::getId)
                .toList();
    }

    /**
     * 게시글을 잠그고 작성 중인지 확인한다. 부르는 쪽의 트랜잭션이 끝날 때까지 승인과 편집이 기다린다.
     *
     * @throws ApplicationException {@code POST_NOT_FOUND}: 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때
     */
    @Transactional
    public void lockDraft(Long postId) {
        lockDraft(postId, PostExceptionCode.POST_NOT_FOUND);
    }

    /**
     * 파일을 지우기 위해 게시글을 잠그고 작성 중인지 확인한다.
     *
     * @throws ApplicationException {@code POST_FILE_DELETE_FAILED}: 게시글이 없을 때,
     *         {@code POST_NOT_DRAFT}: 작성 중인 글이 아닐 때
     */
    @Transactional
    public void lockDraftForRemove(Long postId) {
        lockDraft(postId, PostExceptionCode.POST_FILE_DELETE_FAILED);
    }

    private void lockDraft(Long postId, PostExceptionCode notFound) {
        postRepository.findWithLockById(postId)
                .orElseThrow(() -> new ApplicationException(notFound))
                .requireDraft();
    }

    /**
     * 게시글에서 파일을 뺀다. {@link #lockDraftForRemove}로 잠근 뒤에 부른다.
     *
     * @return 저장소에서 지울 위치. 복제한 글이 같은 원본을 쓰고 있으면 비어 있다
     * @throws ApplicationException {@code POST_FILE_DELETE_FAILED}: 이 게시글의 파일이 아닐 때,
     *         {@code POST_FILE_IN_USE}: 이 파일을 출처로 쓰는 청크가 있을 때
     */
    @Transactional
    public Optional<String> remove(Long postId, Long fileId) {
        PostFile file = postFileRepository.findByIdAndPostId(fileId, postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_FILE_DELETE_FAILED));
        if (postChunkSourceRepository.existsByFileId(fileId)) {
            throw new ApplicationException(PostExceptionCode.POST_FILE_IN_USE);
        }
        postFileRepository.delete(file);
        postFileRepository.flush();
        return postFileRepository.existsByStorageKey(file.getStorageKey())
                ? Optional.empty() : Optional.of(file.getStorageKey());
    }

    /**
     * 게시글의 파일 기록을 모두 지운다. 게시글 삭제 트랜잭션에서만 쓴다.
     *
     * @return 커밋 뒤 저장소에서 지울 위치. 다른 글이 같은 원본을 쓰고 있는 위치는 제외한다
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<String> deleteAll(Long postId) {
        List<String> storageKeys = postFileRepository.findByPostIdOrderByIdAsc(postId).stream()
                .map(PostFile::getStorageKey)
                .distinct()
                .toList();
        postFileRepository.deleteAllByPostId(postId);
        return storageKeys.stream().filter(key -> !postFileRepository.existsByStorageKey(key)).toList();
    }

    @Transactional
    void markParsed(Long postId, Long fileId, int pageCount) {
        find(postId, fileId).parsed(pageCount);
    }

    /** 원본 글의 파일 id를 새 파일 id로 잇는 표를 반환한다. */
    @Transactional
    Map<Long, Long> copyAll(Long postId, Long newPostId) {
        Map<Long, Long> ids = new HashMap<>();
        for (PostFile file : postFileRepository.findByPostIdOrderByIdAsc(postId)) {
            ids.put(file.getId(), postFileRepository.save(file.copyTo(newPostId)).getId());
        }
        return ids;
    }

    private PostFile find(Long postId, Long fileId) {
        return postFileRepository.findByIdAndPostId(fileId, postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_FILE_NOT_FOUND));
    }
}
