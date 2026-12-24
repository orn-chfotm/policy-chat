package com.easypolicy.post.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "post_chunk_sources")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostChunkSource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "source_id")
    private Long id;

    @Column(nullable = false)
    private Long postId;

    @Column(nullable = false)
    private Long chunkId;

    private Long fileId;

    private Integer pageStart;

    private Integer pageEnd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SourceKind sourceKind;

    private PostChunkSource(Long postId, Long chunkId, Long fileId, Integer pageStart, Integer pageEnd,
            SourceKind sourceKind) {
        this.postId = postId;
        this.chunkId = chunkId;
        this.fileId = fileId;
        this.pageStart = pageStart;
        this.pageEnd = pageEnd;
        this.sourceKind = sourceKind;
    }

    public static PostChunkSource pdf(Long postId, Long chunkId, Long fileId, int pageStart, int pageEnd) {
        return new PostChunkSource(postId, chunkId, fileId, pageStart, pageEnd, SourceKind.PDF);
    }

    public static PostChunkSource manual(Long postId, Long chunkId) {
        return new PostChunkSource(postId, chunkId, null, null, null, SourceKind.MANUAL);
    }

    public PostChunkSource copyTo(Long newPostId, Long newChunkId, Long newFileId) {
        return new PostChunkSource(newPostId, newChunkId, newFileId, pageStart, pageEnd, sourceKind);
    }

    public Long getChunkId() {
        return chunkId;
    }

    public Long getFileId() {
        return fileId;
    }

    public Integer getPageStart() {
        return pageStart;
    }

    public Integer getPageEnd() {
        return pageEnd;
    }

    public SourceKind getSourceKind() {
        return sourceKind;
    }
}
