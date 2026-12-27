package com.easypolicy.post.service;

import com.easypolicy.global.error.exception.ApplicationException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 게시글 삭제 API의 진입점. DB 삭제를 커밋한 뒤에 원본 파일을 지우므로 트랜잭션을 걸지 않는다. */
@Service
@RequiredArgsConstructor
public class PostDeletionService {

    private final PostService postService;
    private final PostFileCleaner postFileCleaner;

    /**
     * 게시글과 딸린 행을 지우고, 커밋한 뒤 다른 글이 쓰지 않는 원본 파일을 지운다. 파일을 지우지 못해도 성공이다.
     *
     * @throws ApplicationException 오류는 {@link PostService#delete}와 같다
     */
    public void delete(Long postId) {
        List<String> storageKeys = postService.delete(postId);
        postFileCleaner.deleteAll(storageKeys);
    }
}
