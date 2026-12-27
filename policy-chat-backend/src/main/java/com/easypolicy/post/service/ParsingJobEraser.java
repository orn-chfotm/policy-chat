package com.easypolicy.post.service;

/** 게시글을 지울 때 텍스트 추출 Job을 지운다. {@code parsing}이 구현한다. */
public interface ParsingJobEraser {

    /** 이 글의 추출 Job을 모두 지운다. 대기·진행 중인 Job이 없을 때만 부른다. */
    void deleteAll(Long postId);
}
