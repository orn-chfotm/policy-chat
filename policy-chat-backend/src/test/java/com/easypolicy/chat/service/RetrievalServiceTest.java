package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.easypolicy.ai.adapter.EmbeddingProperties;
import com.easypolicy.ai.adapter.OllamaEmbeddingAdapter;
import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.ai.port.EmbeddingPort;
import com.easypolicy.board.service.BoardService;
import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.chat.dto.RetrievedContext;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.port.HybridHits;
import com.easypolicy.search.port.SearchException;
import com.easypolicy.search.port.SearchHit;
import com.easypolicy.search.port.SearchPort;
import com.easypolicy.search.port.SearchScope;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** port를 mock으로 바꿔 호출 순서와 전달 값을 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class RetrievalServiceTest {

    private static final String QUESTION = "비밀질문 화분 수당";

    private final BoardService boardService = mock(BoardService.class);
    private final EmbeddingPort embeddingPort = mock(EmbeddingPort.class);
    private final SearchPort searchPort = mock(SearchPort.class);
    private final float[] vector = {1f};

    @BeforeEach
    void stubs() {
        when(boardService.getActivePostIds()).thenReturn(List.of(1L, 2L));
        when(embeddingPort.embed(anyList())).thenReturn(List.of(vector));
        hits(List.of(), List.of());
        when(searchPort.findRelated(any(), anyList())).thenReturn(List.of());
    }

    @Test
    void 활성_글이_없으면_임베딩도_검색도_부르지_않는다() {
        when(boardService.getActivePostIds()).thenReturn(List.of());

        RetrievedContext result = service().retrieve(QUESTION);

        verify(boardService).getActivePostIds();
        verifyNoInteractions(embeddingPort, searchPort);
        assertThat(result.chunks()).isEmpty();
        assertThat(result.topVectorScore()).isNull();
    }

    @Test
    void 활성_글_임베딩_검색_관련_조회_순서로_한_번씩_부른다() {
        List<ChunkDocument> chunks = LongStream.rangeClosed(1, 7).mapToObj(id -> chunk(1, id).build()).toList();
        hits(chunks.stream().map(c -> new SearchHit(c, 1)).toList(), List.of());

        service().retrieve(QUESTION);

        SearchScope scope = new SearchScope(List.of(1L, 2L), LocalDate.of(2026, 6, 15));
        InOrder order = inOrder(boardService, embeddingPort, searchPort);
        order.verify(boardService).getActivePostIds();
        order.verify(embeddingPort).embed(List.of(QUESTION));
        order.verify(searchPort).searchHybrid(scope, QUESTION, List.of(), vector);
        order.verify(searchPort).findRelated(scope, chunks.subList(0, 5));
        order.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "제12조 화분 수당 | 제12조",
            "12조 내용 알려줘 | 제12조",
            "제 12 조가 뭐야 | 제12조",
            "제12조의2 알려줘 | 제12조의2",
            "제12조의 2항 알려줘 | 제12조",
            "제3조와 제5조의3 차이 | 제3조,제5조의3",
            "화분 수당 조항 알려줘 | ''"
    })
    void 질문의_조항_번호를_저장_형식으로_넘긴다(String question, String expected) {
        service().retrieve(question);

        ArgumentCaptor<List<String>> clauseNos = ArgumentCaptor.captor();
        verify(searchPort).searchHybrid(any(), any(), clauseNos.capture(), any());
        assertThat(clauseNos.getValue())
                .containsExactlyInAnyOrderElementsOf(expected.isEmpty() ? List.of() : List.of(expected.split(",")));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-06-14T14:59:59Z, 2026-06-14",
            "2026-06-14T15:00:00Z, 2026-06-15"
    })
    void 기준일은_서울_날짜다(Instant now, LocalDate expected) {
        service(Clock.fixed(now, ZoneOffset.UTC)).retrieve(QUESTION);

        ArgumentCaptor<SearchScope> scope = ArgumentCaptor.captor();
        verify(searchPort).searchHybrid(scope.capture(), any(), anyList(), any());
        assertThat(scope.getValue().date()).isEqualTo(expected);
    }

    @Test
    void 최고_벡터_점수는_상위_5개에_못_든_kNN_1위의_점수다() {
        ChunkDocument top = chunk(1, 99).build();
        List<SearchHit> lexical = LongStream.rangeClosed(1, 5)
                .mapToObj(id -> new SearchHit(chunk(1, id).build(), 10 - id))
                .toList();
        List<SearchHit> dense = new java.util.ArrayList<>(List.of(new SearchHit(top, 0.95)));
        lexical.forEach(hit -> dense.add(new SearchHit(hit.chunk(), 0.7)));
        hits(lexical, dense);

        RetrievedContext result = service().retrieve(QUESTION);

        assertThat(result.chunks()).extracting(c -> c.chunk().chunkId()).containsExactly(1L, 2L, 3L, 4L, 5L);
        assertThat(result.chunks()).extracting(ContextChunk::vectorScore).containsOnly(0.7);
        assertThat(result.topVectorScore()).isEqualTo(0.95);
    }

    @Test
    void BM25로만_잡힌_청크의_벡터_점수는_null이다() {
        hits(List.of(new SearchHit(chunk(1, 1).build(), 5)), List.of(new SearchHit(chunk(1, 2).build(), 0.8)));

        RetrievedContext result = service().retrieve(QUESTION);

        assertThat(result.chunks()).extracting(ContextChunk::vectorScore).containsExactly(null, 0.8);
        assertThat(result.topVectorScore()).isEqualTo(0.8);
    }

    @Test
    void kNN_결과가_없으면_최고_벡터_점수는_null이다() {
        hits(List.of(new SearchHit(chunk(1, 1).build(), 5)), List.of());

        RetrievedContext result = service().retrieve(QUESTION);

        assertThat(result.chunks()).hasSize(1);
        assertThat(result.topVectorScore()).isNull();
    }

    @Test
    void 예산을_1위가_넘어도_최고_벡터_점수는_남는다() {
        // 본문만 6001자 = 4001토큰이라 예산 4000을 넘는다
        ChunkDocument big = chunk(1, 1).content("가".repeat(6001)).build();
        hits(List.of(), List.of(new SearchHit(big, 0.8)));

        RetrievedContext result = service().retrieve(QUESTION);

        assertThat(result.chunks()).isEmpty();
        assertThat(result.topVectorScore()).isEqualTo(0.8);
    }

    @Test
    void 임베딩_실패는_그대로_던지고_검색하지_않는다(CapturedOutput output) {
        var failure = new EmbeddingException(EmbeddingException.Reason.UNAVAILABLE, "실패");
        when(embeddingPort.embed(anyList())).thenThrow(failure);

        assertThat(catchThrowable(() -> service().retrieve(QUESTION))).isSameAs(failure);

        verify(embeddingPort).embed(anyList());
        verifyNoInteractions(searchPort);
        assertThat(output.getAll()).doesNotContain("비밀질문");
    }

    @Test
    void 실제_임베딩_어댑터의_연결_실패에도_질문이_새지_않는다(CapturedOutput output) {
        var adapter = new OllamaEmbeddingAdapter(new EmbeddingProperties("http://localhost:1", "bge-m3", "test",
                Duration.ofSeconds(5)));
        var service = new RetrievalService(boardService, adapter, searchPort, builder(), clock());

        Throwable thrown = catchThrowable(() -> service.retrieve(QUESTION));

        assertThat(thrown).isInstanceOf(EmbeddingException.class);
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            assertThat(String.valueOf(cause.getMessage())).doesNotContain("비밀질문");
        }
        assertThat(output.getAll()).doesNotContain("비밀질문");
    }

    @Test
    void 검색_실패는_그대로_던지고_다시_부르지_않는다(CapturedOutput output) {
        var failure = new SearchException(SearchException.Reason.UNAVAILABLE, "실패");
        when(searchPort.searchHybrid(any(), any(), anyList(), any())).thenThrow(failure);

        assertThat(catchThrowable(() -> service().retrieve(QUESTION))).isSameAs(failure);

        verify(searchPort).searchHybrid(any(), any(), anyList(), any());
        verify(searchPort, never()).findRelated(any(), anyList());
        assertThat(output.getAll()).doesNotContain("비밀질문");
    }

    @Test
    void 관련_청크_조회_실패도_빈_결과로_바꾸지_않는다(CapturedOutput output) {
        var failure = new SearchException(SearchException.Reason.REJECTED, "실패");
        hits(List.of(new SearchHit(chunk(1, 1).content("비밀본문").build(), 5)), List.of());
        when(searchPort.findRelated(any(), anyList())).thenThrow(failure);

        assertThat(catchThrowable(() -> service().retrieve(QUESTION))).isSameAs(failure);

        verify(searchPort).findRelated(any(), anyList());
        assertThat(output.getAll()).doesNotContain("비밀질문", "비밀본문");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "제4조 3교대 수당 | 제4조",
            "제 4 조 원칙 | 제4조",
            "4조의2 내용 | 제4조의2",
            "규정 12조 알려줘 | 제12조",
            "4조 3교대 수당 | ''",
            "4조3교대 수당 | ''",
            "4조 교대 근무 | ''",
            "3교대 4조 수당 | ''",
            "3조 원 예산 | ''",
            "3조원 예산 | ''",
            "2인 1조 근무 수칙 | ''",
            "2인1조 근무 수칙 | ''",
            "2인 12조 편성 | ''",
            "3조로 나눠 근무 | ''",
            "3조씩 근무 | ''",
            "3조별 당번 | ''",
            "4조를 편성하는 기준 | ''",
            "1조를 이루는 인원 | ''",
            "1.5조 규모 | ''",
            "1,000조 규모 | ''",
            "과제 4조 3교대 | ''",
            "2인 1조일 때 제7조 적용 | 제7조",
            "4조 3교대의 근거는 12조야? | 제12조"
    })
    void 조항이_아닌_조는_조항_번호로_읽지_않는다(String question, String expected) {
        service().retrieve(question);

        ArgumentCaptor<List<String>> clauseNos = ArgumentCaptor.captor();
        verify(searchPort).searchHybrid(any(), any(), clauseNos.capture(), any());
        assertThat(clauseNos.getValue())
                .containsExactlyInAnyOrderElementsOf(expected.isEmpty() ? List.of() : List.of(expected.split(",")));
    }

    @Test
    void 질문의_조항_번호와_같은_핵심_청크가_있으면_clauseMatched다() {
        hits(List.of(new SearchHit(chunk(1, 1).build(), 5),
                new SearchHit(chunk(1, 2).clauseNo("제12조").build(), 4)), List.of());

        assertThat(service().retrieve("제12조 알려줘").clauseMatched()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "제12조 알려줘, 제120조",
            "제12조 알려줘, 제12조의2",
            "제12조의2 알려줘, 제12조",
            "12조 원 알려줘, 제12조",
            "화분 수당 알려줘, 제12조"
    })
    void 조항_번호가_정확히_같지_않으면_clauseMatched가_아니다(String question, String clauseNo) {
        hits(List.of(new SearchHit(chunk(1, 1).clauseNo(clauseNo).build(), 5)), List.of());

        assertThat(service().retrieve(question).clauseMatched()).isFalse();
    }

    @Test
    void 조항이_같은_청크가_관련_청크이면_clauseMatched가_아니다() {
        hits(List.of(new SearchHit(chunk(1, 1).relations(2).build(), 5)), List.of());
        when(searchPort.findRelated(any(), anyList()))
                .thenReturn(List.of(chunk(1, 2).clauseNo("제12조").build()));

        RetrievedContext result = service().retrieve("제12조 알려줘");

        assertThat(result.chunks()).hasSize(2);
        assertThat(result.clauseMatched()).isFalse();
    }

    @Test
    void 조항이_같은_핵심_청크가_예산에서_빠지면_clauseMatched가_아니고_essentialDropped다() {
        ChunkDocument big = chunk(1, 1).clauseNo("제12조").content("가".repeat(6001)).build();
        hits(List.of(new SearchHit(big, 5)), List.of());

        RetrievedContext result = service().retrieve("제12조 알려줘");

        assertThat(result.clauseMatched()).isFalse();
        assertThat(result.essentialDropped()).isTrue();
    }

    @Test
    void 예외_청크가_예산에서_빠지면_essentialDropped다() {
        hits(List.of(new SearchHit(chunk(1, 1).exceptionRelations(2).build(), 5)), List.of());
        when(searchPort.findRelated(any(), anyList()))
                .thenReturn(List.of(chunk(1, 2).content("가".repeat(6001)).build()));

        assertThat(service().retrieve(QUESTION).essentialDropped()).isTrue();
    }

    @Test
    void 고른_청크는_임베딩과_하이브리드_검색_없이_관련_청크와_함께_만든다() {
        ChunkDocument selected = chunk(1, 10).clauseNo("제12조").relations(20).build();
        ChunkDocument related = chunk(1, 20).build();
        found(selected);
        when(searchPort.findRelated(any(), anyList())).thenReturn(List.of(related));

        RetrievedContext result = selected();

        assertThat(result.chunks()).containsExactly(new ContextChunk(true, selected, null),
                new ContextChunk(false, related, null));
        assertThat(result.topVectorScore()).isNull();
        assertThat(result.clauseMatched()).isFalse();
        assertThat(result.essentialDropped()).isFalse();
        ArgumentCaptor<SearchScope> scope = ArgumentCaptor.captor();
        verify(searchPort).findChunk(scope.capture(), eq(1L), eq(10L));
        assertThat(scope.getValue().postIds()).contains(1L);
        assertThat(scope.getValue().date()).isEqualTo(LocalDate.of(2026, 6, 15));
        verify(searchPort).findRelated(scope.getValue(), List.of(selected));
        verify(searchPort, never()).searchHybrid(any(), any(), any(), any());
        verifyNoInteractions(embeddingPort);
    }

    @Test
    void 고른_청크의_글이_활성_글이_아니면_ES를_부르지_않는다() {
        RetrievalService service = service();

        assertThat(service.retrieveSelected(3L, 10L)).isEmpty();
        assertThat(service.isSelectable(3L, 10L)).isFalse();

        verifyNoInteractions(searchPort, embeddingPort);
    }

    @Test
    void 고른_청크가_없으면_빈_값이고_관련_청크를_찾지_않는다() {
        when(searchPort.findChunk(any(), any(), any())).thenReturn(Optional.empty());

        assertThat(service().retrieveSelected(1L, 10L)).isEmpty();

        verify(searchPort).findChunk(any(), eq(1L), eq(10L));
        verify(searchPort, never()).findRelated(any(), anyList());
        verifyNoInteractions(embeddingPort);
    }

    @Test
    void 고른_청크가_예산을_넘으면_빈_근거와_essentialDropped다() {
        found(chunk(1, 10).content("가".repeat(6001)).build());

        RetrievedContext result = selected();

        assertThat(result.chunks()).isEmpty();
        assertThat(result.essentialDropped()).isTrue();
    }

    @Test
    void 고른_청크의_예외_청크가_예산에서_빠지면_essentialDropped다() {
        found(chunk(1, 10).exceptionRelations(20).build());
        when(searchPort.findRelated(any(), anyList()))
                .thenReturn(List.of(chunk(1, 20).content("가".repeat(6001)).build()));

        assertThat(selected().essentialDropped()).isTrue();
    }

    @Test
    void 존재_확인은_청크만_찾고_관련_청크와_임베딩을_부르지_않는다() {
        found(chunk(1, 10).relations(20).build());

        assertThat(service().isSelectable(1L, 10L)).isTrue();

        verify(searchPort).findChunk(any(), eq(1L), eq(10L));
        verify(searchPort, never()).findRelated(any(), anyList());
        verify(searchPort, never()).searchHybrid(any(), any(), any(), any());
        verifyNoInteractions(embeddingPort);
    }

    @Test
    void 고른_청크_조회_실패는_그대로_던진다() {
        var failure = new SearchException(SearchException.Reason.UNAVAILABLE, "실패");
        when(searchPort.findChunk(any(), any(), any())).thenThrow(failure);

        assertThat(catchThrowable(() -> service().retrieveSelected(1L, 10L))).isSameAs(failure);
        assertThat(catchThrowable(() -> service().isSelectable(1L, 10L))).isSameAs(failure);
    }

    @Test
    void 원문_조회는_오늘_날짜로_청크_하나만_찾는다() {
        ChunkDocument selected = chunk(1, 10).relations(20).build();
        found(selected);

        assertThat(service().findSelectedChunk(1L, 10L)).contains(selected);

        ArgumentCaptor<SearchScope> scope = ArgumentCaptor.captor();
        verify(searchPort).findChunk(scope.capture(), eq(1L), eq(10L));
        assertThat(scope.getValue()).isEqualTo(new SearchScope(List.of(1L), LocalDate.of(2026, 6, 15)));
        verify(searchPort, never()).findRelated(any(), anyList());
        verify(searchPort, never()).searchHybrid(any(), any(), any(), any());
        verifyNoInteractions(embeddingPort);
    }

    @Test
    void 원문_조회는_활성_글이_아니면_ES를_부르지_않는다() {
        assertThat(service().findSelectedChunk(3L, 10L)).isEmpty();

        verifyNoInteractions(searchPort, embeddingPort);
    }

    @Test
    void 원문_조회에서_청크가_없거나_시행일_밖이면_빈_값이다() {
        when(searchPort.findChunk(any(), any(), any())).thenReturn(Optional.empty());

        assertThat(service().findSelectedChunk(1L, 10L)).isEmpty();
    }

    @Test
    void 재확인할_청크가_없으면_true다() {
        assertThat(service().isStillValid(List.of())).isTrue();

        verifyNoInteractions(searchPort, embeddingPort);
    }

    @Test
    void 모든_청크가_활성_글이고_시행_중이면_true다() {
        LocalDate today = LocalDate.of(2026, 6, 15);
        List<ChunkDocument> chunks = List.of(
                chunk(1, 1).build(),
                chunk(1, 2).effective(today, null).build(),
                chunk(2, 3).effective(null, today.plusDays(1)).build());

        assertThat(service().isStillValid(chunks)).isTrue();

        verifyNoInteractions(searchPort, embeddingPort);
    }

    @ParameterizedTest
    @CsvSource({
            "3, ,",
            "1, 2026-06-16,",
            "1, , 2026-06-15",
            "1, , 2026-06-14"
    })
    void 청크_하나라도_조건을_벗어나면_false다(long postId, LocalDate from, LocalDate to) {
        List<ChunkDocument> chunks = List.of(chunk(1, 1).build(), chunk(postId, 2).effective(from, to).build());

        assertThat(service().isStillValid(chunks)).isFalse();

        verify(boardService).getActivePostIds();
        verifyNoInteractions(searchPort, embeddingPort);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-06-14T14:59:59Z, false",
            "2026-06-14T15:00:00Z, true"
    })
    void 재확인의_기준일은_서울_날짜다(Instant now, boolean expected) {
        ChunkDocument fromToday = chunk(1, 1).effective(LocalDate.of(2026, 6, 15), null).build();

        assertThat(service(Clock.fixed(now, ZoneOffset.UTC)).isStillValid(List.of(fromToday))).isEqualTo(expected);
    }

    private RetrievedContext selected() {
        Optional<RetrievedContext> result = service().retrieveSelected(1L, 10L);
        assertThat(result).isPresent();
        return result.get();
    }

    private void found(ChunkDocument chunk) {
        when(searchPort.findChunk(any(), any(), any())).thenReturn(Optional.of(chunk));
    }

    private void hits(List<SearchHit> lexical, List<SearchHit> dense) {
        when(searchPort.searchHybrid(any(), any(), any(), any())).thenReturn(new HybridHits(lexical, dense));
    }

    private RetrievalService service() {
        return service(clock());
    }

    private RetrievalService service(Clock clock) {
        return new RetrievalService(boardService, embeddingPort, searchPort, builder(), clock);
    }

    private static ContextBuilder builder() {
        return new ContextBuilder(new ChatProperties(4000, 0.67, 1,
                new ChatProperties.Queue(5, java.time.Duration.ofMinutes(5)), java.util.List.of()));
    }

    private static Clock clock() {
        return Clock.fixed(Instant.parse("2026-06-15T03:00:00Z"), ZoneOffset.UTC);
    }
}
