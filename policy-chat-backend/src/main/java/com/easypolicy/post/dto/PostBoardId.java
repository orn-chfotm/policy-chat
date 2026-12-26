package com.easypolicy.post.dto;

/** 게시글이 속한 게시판. Entity를 영속성 컨텍스트에 올리지 않고 읽을 때 쓴다. */
public record PostBoardId(Long boardId) {
}
