package com.easypolicy.parsing.chunking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.easypolicy.parsing.extract.ExtractedPdf;
import com.easypolicy.parsing.extract.ExtractedPdf.Block;
import com.easypolicy.parsing.extract.ExtractedPdf.Page;
import com.easypolicy.post.domain.ChunkType;
import com.easypolicy.post.dto.DraftChunk;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class DraftChunkerTest {

    @Test
    void splitsByClauseUnderChapterAndSection() {
        List<DraftChunk> chunks = chunk(
                page(1, "취업규칙", "제1장 총칙", "제1조(목적) 이 규칙은 근로조건을 정한다.", "제2장 휴가", "제1절 연차"),
                page(2, "제 25 조 (연차휴가)", "① 1년 이상 근무하면 15일을 준다.", "제5조에 따라 신청한다."),
                page(3, "② 제5조(신청)의 절차를 따른다.", "제25조의2(반차)", "반차는 4시간이다.",
                        "부칙", "제1조(시행일) 2026년 1월 1일부터 시행한다.", "[별표 1] 경조금", "결혼 50만원"));

        assertThat(chunks).extracting(chunk -> chunk.content().type(), chunk -> chunk.content().title(),
                chunk -> chunk.content().clauseNo(), chunk -> parentTitle(chunks, chunk),
                DraftChunk::pageStart, DraftChunk::pageEnd).containsExactly(
                tuple(ChunkType.CONTENT, "취업규칙", null, null, 1, 1),
                tuple(ChunkType.GROUP, "제1장 총칙", null, null, 1, 1),
                tuple(ChunkType.CONTENT, "목적", "제1조", "제1장 총칙", 1, 1),
                tuple(ChunkType.GROUP, "제2장 휴가", null, null, 1, 1),
                tuple(ChunkType.GROUP, "제1절 연차", null, "제2장 휴가", 1, 1),
                tuple(ChunkType.CONTENT, "연차휴가", "제25조", "제1절 연차", 2, 3),
                tuple(ChunkType.CONTENT, "반차", "제25조의2", "제1절 연차", 3, 3),
                tuple(ChunkType.GROUP, "부칙", null, null, 3, 3),
                tuple(ChunkType.CONTENT, "시행일", "제1조", "부칙", 3, 3),
                tuple(ChunkType.CONTENT, "[별표 1] 경조금", "별표 1", null, 3, 3));
        assertThat(chunks.get(5).content().content()).isEqualTo("""
                제 25 조 (연차휴가)
                ① 1년 이상 근무하면 15일을 준다.
                제5조에 따라 신청한다.
                ② 제5조(신청)의 절차를 따른다.""");
        assertThat(chunks).filteredOn(chunk -> chunk.content().type() == ChunkType.GROUP)
                .allSatisfy(chunk -> assertThat(chunk.content().content()).isEmpty());
    }

    @Test
    void splitsByPageWithoutClauseAndSkipsBlankPage() {
        List<DraftChunk> chunks = chunk(page(1, "복리후생", "제1장 안내"), page(2), page(3, "경조휴가", "결혼 7일"));

        assertThat(chunks).extracting(chunk -> chunk.content().title(), chunk -> chunk.content().content(),
                DraftChunk::pageStart).containsExactly(
                tuple("복리후생", "복리후생\n제1장 안내", 1), tuple("경조휴가", "경조휴가\n결혼 7일", 3));
    }

    @Test
    void attachesTableToItsClause() {
        List<DraftChunk> chunks = DraftChunker.chunk(new ExtractedPdf(List.of(new Page(1, List.of(
                new Block(false, "제3조(경조금)"), new Block(true, "결혼 | 50만원"), new Block(false, "표 다음 글"))))));

        assertThat(chunks).hasSize(2);
        assertThat(chunks.get(0).content().content()).isEqualTo("제3조(경조금)\n표 다음 글");
        assertThat(chunks.get(1).content().type()).isEqualTo(ChunkType.TABLE);
        assertThat(chunks.get(1).parentKey()).isEqualTo(chunks.get(0).key());
    }

    @Test
    void cutsLongTitleAndReturnsEmptyForNoText() {
        assertThat(chunk(page(1, "가".repeat(201))).getFirst().content().title()).hasSize(200);
        assertThat(chunk(page(1))).isEmpty();
    }

    private static List<DraftChunk> chunk(Page... pages) {
        return DraftChunker.chunk(new ExtractedPdf(List.of(pages)));
    }

    private static Page page(int number, String... lines) {
        return new Page(number, Stream.of(lines).map(line -> new Block(false, line)).toList());
    }

    private static String parentTitle(List<DraftChunk> chunks, DraftChunk chunk) {
        return chunks.stream().filter(parent -> parent.key().equals(chunk.parentKey()))
                .map(parent -> parent.content().title()).findFirst().orElse(null);
    }
}
