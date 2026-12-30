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
    // "제"가 붙으면 항상 조항이다. "과제 4조"처럼 앞에 한글이 붙은 "제"는 낱말의 끝 글자라 제외한다
    private static final Pattern EXPLICIT_PREFIX = Pattern.compile("(?<![가-힣])제\\s*$");
    // "1.5조"는 금액이고, "2인 1조"와 "3교대 4조"는 근무 편성이다
    private static final Pattern NOT_CLAUSE_PREFIX = Pattern.compile("([\\d.,]|\\d\\s*인\\s*|교대\\s*)$");
    // "4조 3교대", "3조 원", "3조로", "4조를 편성"은 근무조나 금액을 말한다
    private static final Pattern NOT_CLAUSE_SUFFIX =
            Pattern.compile("\\s*(\\d*\\s*교대|원|로|씩|별|[를을]\\s*(편성|이루|이뤄))");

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
        SearchScope scope = new SearchScope(postIds, today());
        float[] vector = embeddingPort.embed(List.of(question)).getFirst();
        List<String> clauseNos = clauseNos(question);
        HybridHits hits = searchPort.searchHybrid(scope, question, clauseNos, vector);
        List<RankedChunk> cores = RankFusion.fuse(hits, CORE_LIMIT);
        List<ChunkDocument> related = searchPort.findRelated(scope, cores.stream().map(RankedChunk::chunk).toList());
        Double topVectorScore = hits.dense().isEmpty() ? null : hits.dense().getFirst().score();
        ContextBuilder.Result context = contextBuilder.build(cores, related);
        boolean clauseMatched = context.chunks().stream()
                .anyMatch(chunk -> chunk.core() && clauseNos.contains(chunk.chunk().clauseNo()));
        return new RetrievedContext(context.chunks(), topVectorScore, clauseMatched, context.essentialDropped());
    }

    /**
     * 고른 청크와 그 관련 청크로 근거를 만든다. 임베딩과 하이브리드 검색을 하지 않으며 {@code topVectorScore}는 null,
     * {@code clauseMatched}는 false다. 글이 활성 글이 아니면 ES를 부르지 않는다. 활성 글이 아니거나 청크가 없거나 시행일
     * 조건에 맞지 않으면 빈 값이다.
     *
     * @throws com.easypolicy.search.port.SearchException 조회에 실패했을 때
     */
    public Optional<RetrievedContext> retrieveSelected(Long postId, Long chunkId) {
        SearchScope scope = new SearchScope(List.of(postId), today());
        return findSelected(scope, postId, chunkId).map(selected -> {
            ContextBuilder.Result context = contextBuilder.build(List.of(new RankedChunk(selected, null)),
                    searchPort.findRelated(scope, List.of(selected)));
            return new RetrievedContext(context.chunks(), null, false, context.essentialDropped());
        });
    }

    /**
     * 고른 청크 하나. 임베딩, 하이브리드 검색, 관련 청크 조회를 하지 않는다. 조건은 {@link #retrieveSelected}와 같다.
     *
     * @throws com.easypolicy.search.port.SearchException 조회에 실패했을 때
     */
    public Optional<ChunkDocument> findSelectedChunk(Long postId, Long chunkId) {
        throw new UnsupportedOperationException("구현 전");
    }

    /**
     * {@link #retrieveSelected}가 값을 돌려줄 청크인지 확인한다. 관련 청크는 찾지 않는다.
     *
     * @throws com.easypolicy.search.port.SearchException 조회에 실패했을 때
     */
    public boolean isSelectable(Long postId, Long chunkId) {
        return findSelected(new SearchScope(List.of(postId), today()), postId, chunkId).isPresent();
    }

    /**
     * 모든 청크가 지금의 활성 글이고 서울 날짜 기준의 시행일 조건(시작일 포함, 종료일 제외, 미지정 허용)을 만족하는지
     * 확인한다. 검색 인덱스는 부르지 않는다. 빈 목록이면 true다.
     */
    public boolean isStillValid(Collection<ChunkDocument> chunks) {
        LocalDate today = today();
        List<Long> activePostIds = boardService.getActivePostIds();
        return chunks.stream().allMatch(chunk -> activePostIds.contains(chunk.postId())
                && (chunk.effectiveFrom() == null || !chunk.effectiveFrom().isAfter(today))
                && (chunk.effectiveTo() == null || chunk.effectiveTo().isAfter(today)));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private Optional<ChunkDocument> findSelected(SearchScope scope, Long postId, Long chunkId) {
        if (!boardService.getActivePostIds().contains(postId)) {
            return Optional.empty();
        }
        return searchPort.findChunk(scope, postId, chunkId);
    }

    /** 질문에 적힌 조항 번호를 저장 형식({@code 제N조}, {@code 제N조의M})으로 뽑는다. */
    private static List<String> clauseNos(String question) {
        return CLAUSE_NO.matcher(question).results()
                .filter(match -> isClause(question.substring(0, match.start()), question.substring(match.end())))
                .map(match -> "제" + match.group(1) + "조" + (match.group(2) == null ? "" : match.group(2)))
                .distinct()
                .toList();
    }

    private static boolean isClause(String before, String after) {
        return EXPLICIT_PREFIX.matcher(before).find()
                || !NOT_CLAUSE_PREFIX.matcher(before).find() && !NOT_CLAUSE_SUFFIX.matcher(after).lookingAt();
    }
}
