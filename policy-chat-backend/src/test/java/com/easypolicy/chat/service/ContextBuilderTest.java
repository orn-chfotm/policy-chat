package com.easypolicy.chat.service;

import static com.easypolicy.search.SearchFixtures.chunk;
import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.search.port.ChunkDocument;
import com.easypolicy.search.service.RankedChunk;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 관련 청크의 순서와 중복 제거, 토큰 예산. 1토큰을 1.5자(코드 포인트)로 어림한다. 한 청크의 토큰 수는 제목·breadcrumb·본문의
 * 코드 포인트 수를 합한 뒤 한 번 올림한 값이다.
 */
class ContextBuilderTest {

    @Test
    void 핵심_다음에_관련_청크를_핵심_순위와_관계_종류_순으로_둔다() {
        ChunkDocument first = chunk(1, 100).parent(1).relations(500).build();
        ChunkDocument second = chunk(1, 200).parent(9).build();
        List<ChunkDocument> related = List.of(
                chunk(1, 9).type("GROUP").build(),
                chunk(1, 210).parent(200).type("COMMON_RULE").build(),
                chunk(1, 1).type("GROUP").build(),
                chunk(1, 130).parent(1).type("COMMON_RULE").build(),
                chunk(1, 120).parent(100).type("TABLE").build(),
                chunk(1, 500).build(),
                chunk(1, 110).parent(100).type("EXCEPTION").build());

        List<ContextChunk> result = builder(4000).build(
                List.of(new RankedChunk(first, 0.9), new RankedChunk(second, null)), related).chunks();

        assertThat(ids(result)).containsExactly(100L, 200L, 500L, 110L, 120L, 130L, 1L, 210L, 9L);
        assertThat(result).extracting(ContextChunk::core)
                .containsExactly(true, true, false, false, false, false, false, false, false);
        assertThat(result).extracting(ContextChunk::vectorScore)
                .containsExactly(0.9, null, null, null, null, null, null, null, null);
    }

    @Test
    void 핵심과_겹치거나_이미_나온_관련_청크는_뺀다() {
        ChunkDocument first = chunk(1, 100).parent(1).relations(200).build();
        ChunkDocument second = chunk(1, 200).parent(1).build();
        ChunkDocument parent = chunk(1, 1).type("GROUP").build();

        List<ContextChunk> result = builder(4000).build(
                List.of(new RankedChunk(first, 0.9), new RankedChunk(second, 0.8)),
                List.of(second, parent, parent)).chunks();

        assertThat(ids(result)).containsExactly(100L, 200L, 1L);
        assertThat(result).extracting(ContextChunk::core).containsExactly(true, true, false);
    }

    @Test
    void 예산에_딱_맞으면_모두_넣는다() {
        List<ContextChunk> result = builder(100).build(cores(sized(1, 60), sized(2, 40)), List.of()).chunks();

        assertThat(ids(result)).containsExactly(1L, 2L);
    }

    @Test
    void 핵심_청크가_예산을_넘으면_그_뒤_순위까지_뺀다() {
        List<ContextChunk> result = builder(100)
                .build(cores(sized(1, 60), sized(2, 41), sized(3, 10)), List.of()).chunks();

        assertThat(ids(result)).containsExactly(1L);
    }

    @Test
    void 예산에서_빠진_핵심_청크에서만_나온_관련_청크는_넣지_않는다() {
        ChunkDocument first = sized(1, 60);
        ChunkDocument second = sized(chunk(1, 2).relations(4), 41);
        ChunkDocument third = sized(chunk(1, 3).relations(5), 10);

        List<ContextChunk> result = builder(100)
                .build(cores(first, second, third), List.of(sized(4, 5), sized(5, 5))).chunks();

        assertThat(ids(result)).containsExactly(1L);
    }

    @Test
    void 예산에서_빠진_핵심_청크가_남은_핵심의_관련_청크면_관련_청크로_넣는다() {
        ChunkDocument first = sized(chunk(1, 1).relations(3), 60);
        ChunkDocument second = sized(chunk(1, 2).relations(4), 41);
        ChunkDocument third = sized(3, 10);

        List<ContextChunk> result = builder(100)
                .build(cores(first, second, third), List.of(third, sized(4, 5))).chunks();

        assertThat(ids(result)).containsExactly(1L, 3L);
        assertThat(result).extracting(ContextChunk::core).containsExactly(true, false);
        assertThat(result).extracting(ContextChunk::vectorScore).containsExactly(0.9, null);
    }

    @Test
    void 관련_청크부터_빠지고_핵심_청크는_남는다() {
        ChunkDocument first = sized(chunk(1, 1).relations(3), 60);
        ChunkDocument second = sized(2, 30);

        List<ContextChunk> result = builder(100).build(cores(first, second), List.of(sized(3, 11))).chunks();

        assertThat(ids(result)).containsExactly(1L, 2L);
    }

    @Test
    void 안_들어가는_관련_청크는_건너뛰고_다음_것을_넣는다() {
        ChunkDocument core = sized(chunk(1, 1).relations(2, 3), 60);

        List<ContextChunk> result = builder(100).build(cores(core), List.of(sized(2, 41), sized(3, 40))).chunks();

        assertThat(ids(result)).containsExactly(1L, 3L);
    }

    @Test
    void 핵심_1위가_예산을_1_넘으면_관련_청크도_없이_비고_딱_맞으면_들어간다() {
        ChunkDocument core = sized(chunk(1, 1).relations(2), 101);
        ChunkDocument small = sized(2, 10);

        assertThat(ids(builder(101).build(cores(core), List.of()).chunks())).containsExactly(1L);
        assertThat(builder(100).build(cores(core, sized(3, 10)), List.of(small)).chunks()).isEmpty();
    }

    @Test
    void 토큰_수는_올림해_딱_맞으면_들어가고_한_글자_더하면_1토큰_넘는다() {
        // 90자 = 60토큰, 91자 = 61토큰
        ChunkDocument exact = chunk(1, 1).title("가").breadcrumb("나").content("다".repeat(88)).build();
        ChunkDocument over = chunk(1, 1).title("가").breadcrumb("나").content("다".repeat(89)).build();

        assertThat(ids(builder(60).build(cores(exact), List.of()).chunks())).containsExactly(1L);
        assertThat(builder(60).build(cores(over), List.of()).chunks()).isEmpty();
        assertThat(ids(builder(61).build(cores(over), List.of()).chunks())).containsExactly(1L);
    }

    @Test
    void 토큰_수는_코드_포인트로_세고_본문을_자르지_않는다() {
        // 제목 1 + breadcrumb 1 + 보조 평면 문자 8개 = 10자 = 7토큰. UTF-16 길이(18)로 세면 12토큰이다
        String content = "𠀀".repeat(8);
        ChunkDocument core = chunk(1, 1).title("가").breadcrumb("나").content(content).build();

        List<ContextChunk> result = builder(7).build(cores(core), List.of()).chunks();

        assertThat(result).singleElement().satisfies(context -> assertThat(context.chunk()).isEqualTo(core));
        assertThat(builder(6).build(cores(core), List.of()).chunks()).isEmpty();
    }

    @Test
    void 모두_들어가면_필수_근거가_빠지지_않은_것이다() {
        ChunkDocument core = sized(chunk(1, 1).exceptionRelations(2), 60);

        assertThat(builder(100).build(cores(core), List.of(sized(2, 40))).essentialDropped()).isFalse();
    }

    @Test
    void 핵심_청크가_예산에서_빠지면_필수_근거가_빠진_것이다() {
        assertThat(builder(100).build(cores(sized(1, 60), sized(2, 41)), List.of()).essentialDropped()).isTrue();
        assertThat(builder(100).build(cores(sized(1, 101)), List.of()).essentialDropped()).isTrue();
    }

    @Test
    void 빠진_핵심_청크_하나가_관련_청크로_들어가도_다른_핵심이_빠졌으면_true다() {
        ChunkDocument first = sized(chunk(1, 1).relations(3), 60);
        ChunkDocument second = sized(2, 41);
        ChunkDocument third = sized(3, 10);

        ContextBuilder.Result result = builder(100).build(cores(first, second, third), List.of(third));

        assertThat(ids(result.chunks())).containsExactly(1L, 3L);
        assertThat(result.essentialDropped()).isTrue();
    }

    @Test
    void 관계_종류가_예외인_관련_청크가_빠지면_필수_근거가_빠진_것이다() {
        ChunkDocument core = sized(chunk(1, 1).exceptionRelations(2), 60);

        assertThat(builder(100).build(cores(core), List.of(sized(2, 41))).essentialDropped()).isTrue();
    }

    @Test
    void 유형이_예외인_관련_청크가_빠지면_필수_근거가_빠진_것이다() {
        ChunkDocument child = sized(chunk(1, 1), 60);
        ChunkDocument linked = sized(chunk(1, 1).relations(3), 60);

        assertThat(builder(100).build(cores(child), List.of(sized(chunk(1, 2).parent(1).type("EXCEPTION"), 41)))
                .essentialDropped()).isTrue();
        assertThat(builder(100).build(cores(linked), List.of(sized(chunk(1, 3).type("EXCEPTION"), 41)))
                .essentialDropped()).isTrue();
    }

    @Test
    void 표와_공통과_부모와_참조_청크가_빠진_것은_해당하지_않는다() {
        ChunkDocument core = sized(chunk(1, 10).parent(1).relations(20), 90);
        List<ChunkDocument> related = List.of(
                sized(chunk(1, 20), 20),
                sized(chunk(1, 11).parent(10).type("TABLE"), 20),
                sized(chunk(1, 12).parent(10).type("COMMON_RULE"), 20),
                sized(chunk(1, 13).parent(1).type("COMMON_RULE"), 20),
                sized(chunk(1, 1).type("GROUP"), 20));

        ContextBuilder.Result result = builder(100).build(cores(core), related);

        assertThat(ids(result.chunks())).containsExactly(10L);
        assertThat(result.essentialDropped()).isFalse();
    }

    @Test
    void 다른_핵심을_통해_이미_들어간_예외_청크는_빠진_것이_아니다() {
        ChunkDocument first = sized(chunk(1, 1).relations(3), 40);
        ChunkDocument second = sized(chunk(1, 2).exceptionRelations(3), 40);

        ContextBuilder.Result result = builder(100).build(cores(first, second), List.of(sized(3, 20)));

        assertThat(ids(result.chunks())).containsExactly(1L, 2L, 3L);
        assertThat(result.essentialDropped()).isFalse();
    }

    private static ContextBuilder builder(int tokens) {
        return new ContextBuilder(new ChatProperties(tokens, 0.67, 1,
                new ChatProperties.Queue(5, java.time.Duration.ofMinutes(5)), java.util.List.of()));
    }

    private static ChunkDocument sized(long chunkId, int tokens) {
        return sized(chunk(1, chunkId), tokens);
    }

    /** 전체 {@code tokens * 3 / 2}자(제목 1, breadcrumb 1, 나머지 본문)로 채워 정확히 {@code tokens}토큰을 만든다. */
    private static ChunkDocument sized(com.easypolicy.search.SearchFixtures.Builder builder, int tokens) {
        return builder.title("가").breadcrumb("나").content("다".repeat(tokens * 3 / 2 - 2)).build();
    }

    private static List<RankedChunk> cores(ChunkDocument... chunks) {
        return java.util.Arrays.stream(chunks).map(chunk -> new RankedChunk(chunk, 0.9)).toList();
    }

    private static List<Long> ids(List<ContextChunk> chunks) {
        return chunks.stream().map(context -> context.chunk().chunkId()).toList();
    }
}
