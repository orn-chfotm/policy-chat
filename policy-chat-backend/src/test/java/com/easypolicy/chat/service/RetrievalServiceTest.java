package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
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
