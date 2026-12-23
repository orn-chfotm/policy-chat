package com.easypolicy.post.service;

import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.post.code.PostExceptionCode;
import com.easypolicy.post.domain.Post;
import com.easypolicy.post.domain.PostFile;
import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.dto.PostFileResponse;
import com.easypolicy.post.repository.PostFileRepository;
import com.easypolicy.post.repository.PostRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PostFileService {

    private final PostRepository postRepository;
    private final PostFileRepository postFileRepository;
    private final int maxFilesPerPost;

    public PostFileService(PostRepository postRepository, PostFileRepository postFileRepository,
            @Value("${easy-policy.storage.max-files-per-post}") int maxFilesPerPost) {
        this.postRepository = postRepository;
        this.postFileRepository = postFileRepository;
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
        Post post = postRepository.findWithLockById(postId)
                .orElseThrow(() -> new ApplicationException(PostExceptionCode.POST_NOT_FOUND));
        post.requireDraft();
        if (postFileRepository.countByPostId(postId) + files.size() > maxFilesPerPost) {
            throw new ApplicationException(PostExceptionCode.POST_FILE_COUNT_EXCEEDED);
        }
        return postFileRepository.saveAll(files.stream().map(file -> PostFile.of(postId, file)).toList()).stream()
                .map(PostFile::getId)
                .toList();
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
