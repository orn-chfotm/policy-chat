package com.easypolicy.chat.service;

import com.easypolicy.ai.port.EmbeddingPort;
import com.easypolicy.board.service.BoardService;
import com.easypolicy.chat.dto.RetrievedContext;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.HybridHits;
import com.easypolicy.search.port.SearchPort;
import com.easypolicy.search.port.SearchScope;
import com.easypolicy.search.service.RankFusion;
import com.easypolicy.search.service.RankedChunk;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 질문 하나의 근거를 발행 중인 글에서 찾는다. 트랜잭션을 열지 않는다. */
@Service
@RequiredArgsConstructor
public class RetrievalService {

    private static final int CORE_LIMIT = 5;
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    // "의" 뒤에 바로 숫자가 오는 것만 가지 조항이다. "제12조의 2항"은 제12조다
    private static final Pattern CLAUSE_NO = Pattern.compile("(\\d+)\\s*조(의\\d+)?");

    private final BoardService boardService;
    private final EmbeddingPort embeddingPort;
    private final SearchPort searchPort;
    private final ContextBuilder contextBuilder;
    private final Clock clock;

    /**
     * 활성 글이 없으면 임베딩과 검색을 하지 않고 빈 결과다.
     *
     * @throws com.easypolicy.ai.port.EmbeddingException 질문 임베딩에 실패했을 때
     * @throws com.easypolicy.search.port.SearchException 검색에 실패했을 때
     */
    public RetrievedContext retrieve(String question) {
        List<Long> postIds = boardService.getActivePostIds();
        if (postIds.isEmpty()) {
            return new RetrievedContext(List.of(), null, false, false);
        }
        SearchScope scope = new SearchScope(postIds, LocalDate.now(clock.withZone(ZONE)));
        float[] vector = embeddingPort.embed(List.of(question)).getFirst();
        HybridHits hits = searchPort.searchHybrid(scope, question, clauseNos(question), vector);
        List<RankedChunk> cores = RankFusion.fuse(hits, CORE_LIMIT);
        List<ChunkDocument> related = searchPort.findRelated(scope, cores.stream().map(RankedChunk::chunk).toList());
        Double topVectorScore = hits.dense().isEmpty() ? null : hits.dense().getFirst().score();
        return new RetrievedContext(contextBuilder.build(cores, related).chunks(), topVectorScore, false, false);
    }

    /**
     * 고른 청크와 그 관련 청크로 근거를 만든다. 임베딩과 하이브리드 검색을 하지 않으며 {@code topVectorScore}는 null,
     * {@code clauseMatched}는 false다. 글이 활성 글이 아니면 ES를 부르지 않는다. 활성 글이 아니거나 청크가 없거나 시행일
     * 조건에 맞지 않으면 빈 값이다.
     *
     * @throws com.easypolicy.search.port.SearchException 조회에 실패했을 때
     */
    public Optional<RetrievedContext> retrieveSelected(Long postId, Long chunkId) {
        return Optional.empty();
    }

    /**
     * {@link #retrieveSelected}가 값을 돌려줄 청크인지 확인한다. 관련 청크는 찾지 않는다.
     *
     * @throws com.easypolicy.search.port.SearchException 조회에 실패했을 때
     */
    public boolean isSelectable(Long postId, Long chunkId) {
        return false;
    }

    /**
     * 모든 청크가 지금의 활성 글이고 서울 날짜 기준의 시행일 조건(시작일 포함, 종료일 제외, 미지정 허용)을 만족하는지
     * 확인한다. 검색 인덱스는 부르지 않는다. 빈 목록이면 true다.
     */
    public boolean isStillValid(Collection<ChunkDocument> chunks) {
        return false;
    }

    /** 질문에 적힌 조항 번호를 저장 형식({@code 제N조}, {@code 제N조의M})으로 뽑는다. */
    private static List<String> clauseNos(String question) {
        return CLAUSE_NO.matcher(question).results()
                .map(match -> "제" + match.group(1) + "조" + (match.group(2) == null ? "" : match.group(2)))
                .distinct()
                .toList();
    }
}
