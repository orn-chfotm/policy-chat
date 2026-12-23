package com.easypolicy.post.domain;

import com.easypolicy.global.domain.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "post_files")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostFile extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "file_id")
    private Long id;

    @Column(nullable = false)
    private Long postId;

    @Column(nullable = false, length = 100)
    private String storageKey;

    @Column(nullable = false)
    private String originalName;

    @Column(nullable = false, length = 100)
    private String mime;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 64)
    private String sha256;

    private Integer pageCount;

    private PostFile(Long postId, String storageKey, String originalName, String mime, String sha256,
            Integer pageCount) {
        this.postId = postId;
        this.storageKey = storageKey;
        this.originalName = originalName;
        this.mime = mime;
        this.sha256 = sha256;
        this.pageCount = pageCount;
    }

    public static PostFile of(Long postId, StoredFile stored) {
        return new PostFile(postId, stored.storageKey(), stored.originalName(), stored.mime(), stored.sha256(), null);
    }

    /** 원본 파일은 바뀌지 않으므로 저장 위치를 함께 쓴다. */
    public PostFile copyTo(Long newPostId) {
        return new PostFile(newPostId, storageKey, originalName, mime, sha256, pageCount);
    }

    public void parsed(int pageCount) {
        this.pageCount = pageCount;
    }

    public Long getId() {
        return id;
    }

    public Long getPostId() {
        return postId;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getMime() {
        return mime;
    }

    public String getSha256() {
        return sha256;
    }

    public Integer getPageCount() {
        return pageCount;
    }
}
