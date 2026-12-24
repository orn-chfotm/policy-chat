package com.easypolicy.post.domain;

import com.easypolicy.global.domain.BaseTimeEntity;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.post.code.PostExceptionCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "posts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Post extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "post_id")
    private Long id;

    @Column(nullable = false)
    private Long boardId;

    private Long sourcePostId;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PostStatus status;

    private Instant approvedAt;

    private Instant publishedAt;

    private Post(Long boardId, Long sourcePostId, String title) {
        this.boardId = boardId;
        this.sourcePostId = sourcePostId;
        this.title = title;
        this.status = PostStatus.DRAFT;
    }

    public static Post draft(Long boardId, String title) {
        return new Post(boardId, null, title);
    }

    /** 같은 게시판의 새 {@code DRAFT}를 만든다. 파일과 청크는 따로 복제한다. */
    public Post copy() {
        return new Post(boardId, id, title);
    }

    /** 파일이나 청크가 바뀐 것을 수정 시각에 남긴다. 동시 편집 검사가 이 시각을 쓴다. {@code DRAFT}만 바꿀 수 있다. */
    public void changeContent() {
        requireDraft();
        markUpdated();
    }

    /** 제목을 바꾸고 수정 시각을 남긴다. {@code DRAFT}만 바꿀 수 있다. */
    public void rename(String title) {
        changeContent();
        this.title = title;
    }

    /** 편집을 시작할 때 받은 수정 시각과 다르면 그 사이 글이 바뀐 것이다. */
    public void requireUnchangedSince(Instant updatedAt) {
        if (!getUpdatedAt().equals(updatedAt)) {
            throw new ApplicationException(PostExceptionCode.POST_EDIT_CONFLICT);
        }
    }

    /** 내용을 동결한다. {@code DRAFT}가 아니면 승인할 수 없다. */
    public void approve(Instant now) {
        requireDraft();
        this.status = PostStatus.APPROVED;
        this.approvedAt = now;
    }

    /** 승인한 글과 보관한 과거 글만 발행할 수 있다. */
    public void requirePublishable() {
        if (status != PostStatus.APPROVED && status != PostStatus.ARCHIVED) {
            throw new ApplicationException(PostExceptionCode.POST_NOT_PUBLISHABLE);
        }
    }

    /** 승인한 글이나 과거 글을 발행한다. {@code publishedAt}은 이번 발행 시각이 된다. */
    public void publish(Instant now) {
        requirePublishable();
        this.status = PostStatus.PUBLISHED;
        this.publishedAt = now;
    }

    /** 다른 글이 발행돼 과거 글이 된다. 발행 중인 글만 바꿀 수 있다. */
    public void archive() {
        if (status != PostStatus.PUBLISHED) {
            throw new IllegalStateException("발행 중인 글이 아니다: postId=" + id);
        }
        this.status = PostStatus.ARCHIVED;
    }

    public void requireDraft() {
        if (status != PostStatus.DRAFT) {
            throw new ApplicationException(PostExceptionCode.POST_NOT_DRAFT);
        }
    }

    public Long getId() {
        return id;
    }

    public Long getBoardId() {
        return boardId;
    }

    public Long getSourcePostId() {
        return sourcePostId;
    }

    public String getTitle() {
        return title;
    }

    public PostStatus getStatus() {
        return status;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }
}
