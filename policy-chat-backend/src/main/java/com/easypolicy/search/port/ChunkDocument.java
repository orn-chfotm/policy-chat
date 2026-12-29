package com.easypolicy.search.port;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * 검색 인덱스에 저장하는 청크 하나. {@code parentId}, {@code clauseNo}, 시행일처럼 없는 값은 null이다.
 * {@code effectiveTo}는 그 날짜를 포함하지 않는다.
 */
public record ChunkDocument(
        Long boardId,
        Long postId,
        Long chunkId,
        Long parentId,
        String type,
        List<String> categoryPath,
        String title,
        String content,
        String breadcrumbText,
        String clauseNo,
        List<Long> fileId,
        List<SourceAnchor> sourceAnchor,
        List<Relation> relations,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        float[] embedding
) {
    public static final String COMMON_RULE_TYPE = "COMMON_RULE";
    /** 핵심 청크의 직접 자식 중 함께 가져가는 유형 */
    public static final Set<String> EXTENSION_CHILD_TYPES = Set.of("TABLE", "EXCEPTION", COMMON_RULE_TYPE);

    public ChunkDocument {
        categoryPath = categoryPath == null ? List.of() : List.copyOf(categoryPath);
        fileId = fileId == null ? List.of() : List.copyOf(fileId);
        sourceAnchor = sourceAnchor == null ? List.of() : List.copyOf(sourceAnchor);
        relations = relations == null ? List.of() : List.copyOf(relations);
    }

    /** 출처 하나. 직접 입력이면 {@code sourceKind}만 있다. */
    public record SourceAnchor(String sourceKind, Long fileId, Integer pageStart, Integer pageEnd) {
    }

    /** 연관 청크 하나. */
    public record Relation(Long targetChunkId, String relationType) {
    }

    public static String documentId(Long postId, Long chunkId) {
        return postId + ":" + chunkId;
    }

    public String documentId() {
        return documentId(postId, chunkId);
    }
}
