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

/** 부모-자식은 아니지만 함께 읽어야 하는 청크의 연결. */
@Entity
@Table(name = "chunk_relations")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChunkRelation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "relation_id")
    private Long id;

    @Column(nullable = false)
    private Long postId;

    @Column(nullable = false)
    private Long sourceChunkId;

    @Column(nullable = false)
    private Long targetChunkId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RelationType relationType;

    private ChunkRelation(Long postId, Long sourceChunkId, Long targetChunkId, RelationType relationType) {
        this.postId = postId;
        this.sourceChunkId = sourceChunkId;
        this.targetChunkId = targetChunkId;
        this.relationType = relationType;
    }

    public static ChunkRelation of(Long postId, Long sourceChunkId, Long targetChunkId, RelationType relationType) {
        return new ChunkRelation(postId, sourceChunkId, targetChunkId, relationType);
    }

    public Long getSourceChunkId() {
        return sourceChunkId;
    }

    public Long getTargetChunkId() {
        return targetChunkId;
    }

    public RelationType getRelationType() {
        return relationType;
    }
}
