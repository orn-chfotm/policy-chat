package com.easypolicy.post.service;

/** 게시글을 지울 때 필요한 색인 기록(색인 Job, ES 정리 기록) 처리. {@code indexing}이 구현한다. */
public interface PostIndexingRecords {

    /** 이 글의 색인 Job이 대기·진행 중이면 true. */
    boolean isInProgress(Long postId);

    /**
     * 이 글의 색인 Job을 모두 지운다. 진행 중인 Job이 없을 때만 부른다.
     *
     * @return 지운 Job이 있었으면 true. ES에 문서가 남았을 수 있다는 뜻이다
     */
    boolean deleteAll(Long postId);

    /**
     * 바로 지울 ES 정리 기록을 만든다. 기록이 이미 있으면 시각을 바꾸지 않는다. 호출자의 트랜잭션 안에서 쓴다.
     */
    void scheduleCleanupIfAbsent(Long boardId, Long postId);
}
