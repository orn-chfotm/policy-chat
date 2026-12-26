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
 * ES에서 지울 글의 기록({@code index_cleanups}). QueryDSL로 조회·삭제하기 위한 매핑이다. 등록은 upsert가 필요해
 * {@code IndexCleanupQueryRepository.schedule}이 native query로 하므로 이 Entity를 저장하지 않는다.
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
