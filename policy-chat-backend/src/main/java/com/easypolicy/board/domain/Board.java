package com.easypolicy.board.domain;

import com.easypolicy.global.domain.BaseTimeEntity;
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
@Table(name = "boards")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Board extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "board_id")
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BoardStatus status;

    private Long activePostId;

    private Board(String name) {
        this.name = name;
        this.status = BoardStatus.ACTIVE;
    }

    public static Board create(String name) {
        return new Board(name);
    }

    public void changeStatus(BoardStatus status) {
        this.status = status;
    }

    /** 발행 글을 바꾼다. 색인을 검증한 글에만 부른다. */
    public void activate(Long postId) {
        this.activePostId = postId;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public BoardStatus getStatus() {
        return status;
    }

    public Long getActivePostId() {
        return activePostId;
    }
}
