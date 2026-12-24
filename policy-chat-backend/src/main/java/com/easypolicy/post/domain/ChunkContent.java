package com.easypolicy.post.domain;

import java.time.LocalDate;

/** 청크에서 관리자가 고칠 수 있는 값. */
public record ChunkContent(
        ChunkType type, String title, String content, String clauseNo, LocalDate effectiveFrom, LocalDate effectiveTo) {
}
