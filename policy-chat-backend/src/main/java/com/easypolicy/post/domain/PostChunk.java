package com.easypolicy.post.domain;

import com.easypolicy.global.domain.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "post_chunks")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostChunk extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "chunk_id")
    private Long id;

    @Column(nullable = false)
    private Long postId;

    private Long parentId;

    @Column(nullable = false)
    private int sortOrder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChunkType type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String content;

    @Column(length = 50)
    private String clauseNo;

    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    private PostChunk(Long postId, ChunkContent value) {
        this.postId = postId;
        update(value);
    }

    /** 최상위 청크로 만든다. 위치는 {@link #moveTo}로 정한다. */
    public static PostChunk create(Long postId, ChunkContent value) {
        return new PostChunk(postId, value);
    }

    public final void update(ChunkContent value) {
        this.type = value.type();
        this.title = value.title();
        this.content = value.content();
        this.clauseNo = value.clauseNo();
        this.effectiveFrom = value.effectiveFrom();
        this.effectiveTo = value.effectiveTo();
    }

    public void moveTo(Long parentId, int sortOrder) {
        this.parentId = parentId;
        this.sortOrder = sortOrder;
    }

    public ChunkContent toContent() {
        return new ChunkContent(type, title, content, clauseNo, effectiveFrom, effectiveTo);
    }

    public Long getId() {
        return id;
    }

    public Long getPostId() {
        return postId;
    }

    public Long getParentId() {
        return parentId;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public ChunkType getType() {
        return type;
    }

    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public String getClauseNo() {
        return clauseNo;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public LocalDate getEffectiveTo() {
        return effectiveTo;
    }
}
