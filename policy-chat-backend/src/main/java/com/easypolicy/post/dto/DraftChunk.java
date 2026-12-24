package com.easypolicy.post.dto;

import com.easypolicy.post.domain.ChunkContent;

/**
 * 파일에서 자동으로 만든 초안 청크.
 *
 * @param key 같은 묶음 안에서 청크를 가리키는 값
 * @param parentKey 부모 청크의 key. 최상위는 null. 부모는 목록에서 자식보다 먼저 온다
 */
public record DraftChunk(String key, String parentKey, ChunkContent content, int pageStart, int pageEnd) {
}
