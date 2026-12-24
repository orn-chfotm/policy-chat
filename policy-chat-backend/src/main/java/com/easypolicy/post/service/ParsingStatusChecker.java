package com.easypolicy.post.service;

/** 게시글의 파일에서 텍스트를 추출하는 작업이 남아 있는지 알려 준다. */
public interface ParsingStatusChecker {

    /** 대기 중이거나 진행 중인 작업이 있으면 true. 실패한 작업은 끝난 것으로 본다. */
    boolean isInProgress(Long postId);
}
