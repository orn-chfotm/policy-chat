package com.easypolicy.chat.service;

import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.service.RankedChunk;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 핵심 청크와 관련 청크의 중복을 없애고 토큰 예산 안에서 근거 목록을 만든다. */
@Component
@RequiredArgsConstructor
public class ContextBuilder {

    private final ChatProperties properties;

    /**
     * 핵심 청크(순위 순) 다음에 관련 청크(핵심 순위 순, 그 안에서 연결 관계, 자식, 공통 형제, 부모, chunkId 순)를
     * 둔다. 예산을 넘는 핵심 청크를 만나면 그 뒤 순위까지 빼고, 안 들어가는 관련 청크는 건너뛴다. 청크는 자르지 않는다.
     *
     * <p>빠진 핵심 청크에서만 나온 관련 청크는 넣지 않는다. 빠진 핵심 청크가 남은 핵심 청크의 관련 청크면 다른 관련
     * 청크와 똑같이 다룬다. 중복 제거에서 핵심은 결과에 들어간 핵심만 뜻한다.
     */
    public List<ContextChunk> build(List<RankedChunk> cores, List<ChunkDocument> related) {
        return List.of();
    }
}
