package com.easypolicy.search.port;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * 검색 인덱스의 생성, 색인, 검증용 조회, 삭제.
 *
 * <p>모든 메서드는 실패하면 {@link SearchException}을 던진다. 연결 실패, 시간 초과, 429, 5xx는 {@code UNAVAILABLE},
 * 나머지는 {@code REJECTED}다. 자동 재시도는 하지 않는다. 예외 message에는 본문이 들어가지 않는다.
 */
public interface SearchPort {

    /**
     * 인덱스가 없으면 만든다. 있으면 인덱스에 기록된 모델 profile을 비교한다.
     *
     * @throws SearchException {@code PROFILE_MISMATCH}: 있는 인덱스의 profile이 다를 때
     */
    void ensureIndex(String modelProfile);

    /**
     * 문서를 {@code _id} 기준으로 덮어쓴다. 문서 하나라도 실패하면 예외를 던지며 일부는 저장됐을 수 있다.
     * 인덱스를 만들지 않고 refresh하지 않는다.
     *
     * @throws SearchException {@code REJECTED}: 인덱스가 없거나 ES가 문서를 거절할 때
     */
    void index(List<ChunkDocument> documents);

    /** 지금까지 색인한 문서를 검색에 보이게 한다. */
    void refresh();

    /** 글의 모든 문서 {@code _id}. 건수 제한 없이 refresh된 문서를 모두 돌려준다. */
    Set<String> findDocumentIds(Long postId);

    /** 글의 문서 중 {@code embedding} 필드가 있는 문서 수. */
    long countEmbedded(Long postId);

    /** 글의 문서 중 {@code content}가 {@code text}와 match되는 문서 수. */
    long countByContent(Long postId, String text);

    /**
     * BM25와 kNN(각 20건, num_candidates 100)을 {@code _msearch} 한 번으로 검색한다. 두 검색 모두 {@code scope}의 글과
     * 시행일 조건을 검색 조건에 넣는다. BM25는 제목·본문·breadcrumb와 조항 번호 중 하나 이상이 일치해야 한다. 같은 점수의
     * 순서는 실행마다 같다. 글이 없으면 ES를 부르지 않고 빈 결과다. 검색 하나라도 실패하거나 일부 shard가 실패하면 예외다.
     */
    HybridHits searchHybrid(SearchScope scope, String text, List<String> clauseNos, float[] vector);

    /**
     * 핵심 청크마다 같은 글 안에서 관계 대상, 부모, 직접 자식(표·예외·공통), 공통 형제를 한 단계만 찾는다. 검색은 한
     * 번이고 {@code scope} 조건을 건다. 글이나 핵심 청크가 없으면 ES를 부르지 않고 빈 결과다. 순서는 정하지 않는다.
     * 다른 핵심 청크가 관련 청크에 해당하면 빼지 않고 돌려준다. 중복 제거는 호출하는 쪽이 한다.
     */
    List<ChunkDocument> findRelated(SearchScope scope, List<ChunkDocument> cores);

    /**
     * {@code postId}의 청크 하나를 {@code scope}의 글과 시행일 조건을 건 검색으로 읽는다. ID로 바로 읽지 않는다. 조건에
     * 맞는 청크가 없으면 비어 있고, {@code scope}에 글이 없으면 ES를 부르지 않고 비어 있다. {@code embedding}은 담지
     * 않는다.
     */
    Optional<ChunkDocument> findChunk(SearchScope scope, Long postId, Long chunkId);

    /** 글의 문서를 kNN(k 20, num_candidates 100)으로 검색한 1위의 {@code _score}. 결과가 없으면 비어 있다. */
    OptionalDouble findTopVectorScore(Long postId, float[] vector);

    /**
     * {@code boardId}와 {@code postId}가 모두 같은 문서를 지운다. refresh 전의 문서도 지운다.
     * 인덱스가 없으면 아무것도 하지 않는다. 일부라도 남으면 예외를 던진다.
     */
    void deletePost(Long boardId, Long postId);
}
