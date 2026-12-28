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
import java.util.List;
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
            return new RetrievedContext(List.of(), null);
        }
        SearchScope scope = new SearchScope(postIds, LocalDate.now(clock.withZone(ZONE)));
        float[] vector = embeddingPort.embed(List.of(question)).getFirst();
        HybridHits hits = searchPort.searchHybrid(scope, question, clauseNos(question), vector);
        List<RankedChunk> cores = RankFusion.fuse(hits, CORE_LIMIT);
        List<ChunkDocument> related = searchPort.findRelated(scope, cores.stream().map(RankedChunk::chunk).toList());
        Double topVectorScore = hits.dense().isEmpty() ? null : hits.dense().getFirst().score();
        return new RetrievedContext(contextBuilder.build(cores, related), topVectorScore);
    }

    /** 질문에 적힌 조항 번호를 저장 형식({@code 제N조}, {@code 제N조의M})으로 뽑는다. */
    private static List<String> clauseNos(String question) {
        return CLAUSE_NO.matcher(question).results()
                .map(match -> "제" + match.group(1) + "조" + (match.group(2) == null ? "" : match.group(2)))
                .distinct()
                .toList();
    }
}
