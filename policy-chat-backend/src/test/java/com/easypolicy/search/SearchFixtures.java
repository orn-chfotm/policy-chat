package com.easypolicy.search;

import com.easypolicy.search.port.ChunkDocument;
import java.time.LocalDate;
import java.util.List;

/** 검색 테스트용 지어낸 청크와, 코사인을 손으로 알 수 있는 벡터. */
public final class SearchFixtures {

    private SearchFixtures() {
    }

    /** 첫 축과의 코사인이 {@code cosine}인 단위 벡터. ES의 kNN 점수는 {@code (1 + cosine) / 2}다. */
    public static float[] vector(double cosine) {
        float[] vector = new float[1024];
        vector[0] = (float) cosine;
        vector[1] = (float) Math.sqrt(1 - cosine * cosine);
        return vector;
    }

    public static Builder chunk(long postId, long chunkId) {
        return new Builder(postId, chunkId);
    }

    public static final class Builder {
        private final long postId;
        private final long chunkId;
        private Long parentId;
        private String type = "CONTENT";
        private String title = "안내";
        private String content = "본문";
        private String breadcrumbText = "생활 안내";
        private String clauseNo;
        private List<Long> fileId = List.of();
        private List<ChunkDocument.SourceAnchor> sourceAnchor = List.of();
        private List<ChunkDocument.Relation> relations = List.of();
        private LocalDate effectiveFrom;
        private LocalDate effectiveTo;
        private float[] embedding;

        private Builder(long postId, long chunkId) {
            this.postId = postId;
            this.chunkId = chunkId;
        }

        public Builder parent(long value) {
            parentId = value;
            return this;
        }

        public Builder type(String value) {
            type = value;
            return this;
        }

        public Builder title(String value) {
            title = value;
            return this;
        }

        public Builder content(String value) {
            content = value;
            return this;
        }

        public Builder breadcrumb(String value) {
            breadcrumbText = value;
            return this;
        }

        public Builder clauseNo(String value) {
            clauseNo = value;
            return this;
        }

        public Builder pdf(long file, int pageStart, int pageEnd) {
            fileId = List.of(file);
            sourceAnchor = List.of(new ChunkDocument.SourceAnchor("PDF", file, pageStart, pageEnd));
            return this;
        }

        public Builder manual() {
            sourceAnchor = List.of(new ChunkDocument.SourceAnchor("MANUAL", null, null, null));
            return this;
        }

        public Builder relations(long... targets) {
            relations = java.util.Arrays.stream(targets)
                    .mapToObj(target -> new ChunkDocument.Relation(target, "REFERENCE"))
                    .toList();
            return this;
        }

        public Builder exceptionRelations(long... targets) {
            relations = java.util.Arrays.stream(targets)
                    .mapToObj(target -> new ChunkDocument.Relation(target, "EXCEPTION"))
                    .toList();
            return this;
        }

        public Builder effective(LocalDate from, LocalDate to) {
            effectiveFrom = from;
            effectiveTo = to;
            return this;
        }

        public Builder cosine(double value) {
            embedding = vector(value);
            return this;
        }

        public ChunkDocument build() {
            return new ChunkDocument(1L, postId, chunkId, parentId, type, List.of(), title, content, breadcrumbText,
                    clauseNo, fileId, sourceAnchor, relations, effectiveFrom, effectiveTo, embedding);
        }
    }
}
