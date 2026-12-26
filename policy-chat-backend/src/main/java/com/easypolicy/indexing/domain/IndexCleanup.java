package com.easypolicy.indexing.domain;

import com.easypolicy.global.domain.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * ES에서 지울 글의 기록({@code index_cleanups}). 삭제는 {@code IndexCleanupRepository.deleteByPostId}(멱등 삭제)로 하고, 때가 된
 * 기록의 조회와 등록(upsert)은 DB 시계와 {@code ON CONFLICT}가 필요해 {@code IndexCleanupQueryRepository}가 native
 * query로 한다. 그래서 이 Entity를 저장하지 않는다.
 */
@Entity
@Table(name = "index_cleanups")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IndexCleanup extends BaseTimeEntity {

    @Id
    @Column(name = "post_id")
    private Long postId;

    @Column(nullable = false)
    private Long boardId;

    @Column(nullable = false)
    private Instant dueAt;
}
