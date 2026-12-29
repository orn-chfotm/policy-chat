package com.easypolicy.chat.service;

import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.service.RankedChunk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 핵심 청크와 관련 청크의 중복을 없애고 토큰 예산 안에서 근거 목록을 만든다. 토큰 수는 청크의 제목·breadcrumb·본문의 코드
 * 포인트 합을 1토큰 = 1.5자로 올림한 어림값이다.
 */
@Component
@RequiredArgsConstructor
public class ContextBuilder {

    // 1.5자를 정수 계산으로 나타낸 비율(3자 = 2토큰)
    private static final int CHARS_PER_UNIT = 3;
    private static final int TOKENS_PER_UNIT = 2;
    // 관계 종류와 청크 유형에 함께 쓰는 이름
    private static final String EXCEPTION = "EXCEPTION";

    private final ChatProperties properties;

    /**
     * 핵심 청크(순위 순) 다음에 관련 청크(핵심 순위 순, 그 안에서 연결 관계, 자식, 공통 형제, 부모, chunkId 순)를
     * 둔다. 예산을 넘는 핵심 청크를 만나면 그 뒤 순위까지 빼고, 안 들어가는 관련 청크는 건너뛴다. 청크는 자르지 않는다.
     *
     * <p>빠진 핵심 청크에서만 나온 관련 청크는 넣지 않는다. 빠진 핵심 청크가 남은 핵심 청크의 관련 청크면 다른 관련
     * 청크와 똑같이 다룬다. 중복 제거에서 핵심은 결과에 들어간 핵심만 뜻한다.
     */
    public Result build(List<RankedChunk> cores, List<ChunkDocument> related) {
        List<ContextChunk> result = new ArrayList<>();
        Set<String> added = new HashSet<>();
        int remaining = properties.contextTokens();
        for (RankedChunk core : cores) {
            int tokens = tokens(core.chunk());
            if (tokens > remaining) {
                break;
            }
            remaining -= tokens;
            result.add(new ContextChunk(true, core.chunk(), core.vectorScore()));
            added.add(core.chunk().documentId());
        }
        List<ChunkDocument> included = result.stream().map(ContextChunk::chunk).toList();
        for (ChunkDocument core : included) {
            List<ChunkDocument> linked = related.stream()
                    .filter(chunk -> relationOrder(core, chunk) != null)
                    .sorted(Comparator.comparing((ChunkDocument chunk) -> relationOrder(core, chunk))
                            .thenComparing(ChunkDocument::chunkId))
                    .toList();
            for (ChunkDocument chunk : linked) {
                int tokens = tokens(chunk);
                if (tokens <= remaining && added.add(chunk.documentId())) {
                    remaining -= tokens;
                    result.add(new ContextChunk(false, chunk, null));
                }
            }
        }
        boolean coreDropped = cores.stream().anyMatch(core -> !added.contains(core.chunk().documentId()));
        boolean exceptionDropped = included.stream().anyMatch(core -> related.stream()
                .anyMatch(chunk -> isException(core, chunk) && !added.contains(chunk.documentId())));
        return new Result(result, coreDropped || exceptionDropped);
    }

    /**
     * 근거 목록. {@code essentialDropped}는 예산 때문에 핵심 청크나, 결과에 든 핵심 청크의 예외 청크(관계 종류나 유형이
     * {@code EXCEPTION})가 {@code chunks}에서 빠졌는지다.
     */
    public record Result(List<ContextChunk> chunks, boolean essentialDropped) {
    }

    /** {@code core}의 관련 청크가 아니면 null이고, 맞으면 작을수록 앞에 둔다. */
    private static Integer relationOrder(ChunkDocument core, ChunkDocument chunk) {
        if (!core.postId().equals(chunk.postId())) {
            return null;
        }
        if (core.relations().stream().anyMatch(r -> r.targetChunkId().equals(chunk.chunkId()))) {
            return 0;
        }
        if (core.chunkId().equals(chunk.parentId()) && ChunkDocument.EXTENSION_CHILD_TYPES.contains(chunk.type())) {
            return 1;
        }
        if (core.parentId() != null && Objects.equals(core.parentId(), chunk.parentId())
                && ChunkDocument.COMMON_RULE_TYPE.equals(chunk.type()) && !core.chunkId().equals(chunk.chunkId())) {
            return 2;
        }
        return chunk.chunkId().equals(core.parentId()) ? 3 : null;
    }

    /** {@code chunk}가 {@code core}의 관련 청크이면서 예외인지. */
    private static boolean isException(ChunkDocument core, ChunkDocument chunk) {
        return relationOrder(core, chunk) != null
                && (EXCEPTION.equals(chunk.type()) || core.relations().stream().anyMatch(
                        r -> r.targetChunkId().equals(chunk.chunkId())
                                && EXCEPTION.equals(r.relationType())));
    }

    // 어림값이라 숫자가 많은 표는 실제 토큰이 더 많을 수 있다(측정 예: 166자 표가 132토큰)
    private static int tokens(ChunkDocument chunk) {
        int chars = length(chunk.title()) + length(chunk.breadcrumbText()) + length(chunk.content());
        return (chars * TOKENS_PER_UNIT + CHARS_PER_UNIT - 1) / CHARS_PER_UNIT;
    }

    private static int length(String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }
}
