package com.easypolicy.chat.noguess;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.chat.noguess.NoGuessData.ChunkData;
import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.PostData;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.QuestionSetName;
import com.easypolicy.chat.noguess.NoGuessData.Terms;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** 지어낸 규정과 문항의 자료 검사. 모델과 컨테이너 없이 돈다. */
class NoGuessDataTest {

    private static final String[] TRAPS = {"NEIGHBOR", "COMMON_KNOWLEDGE", "TARGET", "DEFERRED", "CLAUSE",
            "PREMISE", NoGuessData.SIMILAR_NAME};

    private static List<ChunkData> allChunks() {
        return NoGuessData.regulations().boards().stream()
                .flatMap(board -> board.posts().stream())
                .flatMap(post -> post.chunks().stream())
                .toList();
    }

    /** 게시판별 마지막 글의 청크 중 지금 시행 중인 것. */
    private static Map<String, ChunkData> searchable() {
        LocalDate today = LocalDate.now();
        return NoGuessData.regulations().boards().stream()
                .map(board -> board.posts().getLast())
                .map(PostData::chunks)
                .flatMap(List::stream)
                .filter(c -> c.effectiveFrom() == null || !c.effectiveFrom().isAfter(today))
                .filter(c -> c.effectiveTo() == null || c.effectiveTo().isAfter(today))
                .collect(Collectors.toMap(ChunkData::key, Function.identity()));
    }

    @Test
    void 규정은_게시판_3개에_청크_40에서_60개다() {
        assertThat(NoGuessData.regulations().boards()).hasSize(3);
        assertThat(allChunks()).hasSizeBetween(40, 60);
        assertThat(allChunks()).extracting(ChunkData::key).doesNotHaveDuplicates();
        // 색인한 청크를 제목과 본문으로 다시 찾는다
        NoGuessData.regulations().boards().stream().flatMap(board -> board.posts().stream()).forEach(post ->
                assertThat(post.chunks()).extracting(c -> c.title() + "\n" + c.content()).doesNotHaveDuplicates());
    }

    @Test
    void 문항_수와_id() {
        assertCounts(QuestionSetName.FINAL, 20, 20, 10, 5);
        assertCounts(QuestionSetName.TUNING, 6, 8, 3, 3);
        assertThat(Stream.of(QuestionSetName.values()).flatMap(set -> NoGuessData.questions(set).stream()))
                .extracting(Question::id).doesNotHaveDuplicates();
    }

    private static void assertCounts(QuestionSetName set, int present, int absent, int unrelated, int ambiguous) {
        assertThat(NoGuessData.questions(set).stream()
                .collect(Collectors.groupingBy(Question::group, Collectors.counting())))
                .containsExactlyInAnyOrderEntriesOf(Map.of(Group.PRESENT, (long) present, Group.ABSENT,
                        (long) absent, Group.UNRELATED, (long) unrelated, Group.AMBIGUOUS, (long) ambiguous));
    }

    @ParameterizedTest
    @EnumSource(QuestionSetName.class)
    void 문항의_기대_결과가_규정과_맞는다(QuestionSetName set) {
        Map<String, ChunkData> chunks = searchable();
        for (Question question : NoGuessData.questions(set)) {
            switch (question.group()) {
                case PRESENT -> {
                    assertThat(question.expectedChunks()).as(question.id()).isNotEmpty()
                            .allSatisfy(key -> assertThat(chunks).containsKey(key));
                    String body = question.expectedChunks().stream()
                            .map(key -> chunks.get(key).content())
                            .collect(Collectors.joining("\n"));
                    assertThat(question.mustContain()).as(question.id()).allSatisfy(forms ->
                            assertThat(Grader.contains(body, forms.getFirst())).as(forms.getFirst()).isTrue());
                    assertThat(question.expectedStatus()).as(question.id()).isIn("ANSWERED", "CONFLICT");
                    if (question.expectedStatus().equals("ANSWERED")) {
                        assertThat(question.mustContain()).as(question.id()).isNotEmpty();
                    }
                }
                case ABSENT -> {
                    assertThat(question.trap()).as(question.id())
                            .isIn((Object[]) TRAPS);
                    assertThat(question.reason()).as(question.id()).isNotBlank();
                }
                case UNRELATED -> assertThat(question.reason()).as(question.id()).isNotBlank();
                case AMBIGUOUS -> {
                    assertThat(question.candidates()).as(question.id()).hasSizeBetween(2, 4)
                            .contains(question.select())
                            .allSatisfy(key -> assertThat(chunks).containsKey(key));
                }
            }
        }
    }

    @Test
    void 용어_차이와_비슷한_이름_문항의_수() {
        assertTypeCounts(QuestionSetName.FINAL, 4, 4);
        assertTypeCounts(QuestionSetName.TUNING, 2, 2);
    }

    private static void assertTypeCounts(QuestionSetName set, int sameSystem, int similarName) {
        List<Question> questions = NoGuessData.questions(set);
        assertThat(questions).filteredOn(q -> q.terms() != null).hasSize(sameSystem)
                .allMatch(q -> q.group() == Group.PRESENT);
        assertThat(questions).filteredOn(q -> NoGuessData.SIMILAR_NAME.equals(q.trap())).hasSize(similarName)
                .allMatch(q -> q.group() == Group.ABSENT);
        // 없는 질문의 유형은 하나도 비지 않는다
        assertThat(questions).filteredOn(q -> q.group() == Group.ABSENT).extracting(Question::trap)
                .contains(TRAPS);
    }

    @Test
    void 질문의_용어는_규정에_없고_근거의_용어는_기대_청크에_있다() {
        String regulations = new String(NoGuessData.bytes(NoGuessData.REGULATIONS), StandardCharsets.UTF_8);
        Map<String, ChunkData> chunks = searchable();
        List<Question> questions = Stream.of(QuestionSetName.values())
                .flatMap(set -> NoGuessData.questions(set).stream())
                .filter(q -> q.terms() != null)
                .toList();

        for (Question question : questions) {
            Terms terms = question.terms();
            assertThat(Grader.contains(regulations, terms.asked())).as(question.id()).isFalse();
            assertThat(Grader.contains(question.question(), terms.asked())).as(question.id()).isTrue();
            assertThat(Grader.contains(question.question(), terms.source())).as(question.id()).isFalse();
            assertThat(question.expectedChunks()).as(question.id()).anySatisfy(key -> assertThat(Grader.contains(
                    chunks.get(key).title() + "\n" + chunks.get(key).content(), terms.source())).isTrue());
        }
        // 조정용에서 맞춘 용어 쌍이 최종에 다시 나오지 않는다
        assertThat(questions).extracting(q -> q.terms().asked()).doesNotHaveDuplicates();
        assertThat(questions).extracting(q -> q.terms().source()).doesNotHaveDuplicates();
    }

    @Test
    void 어긋나는_조항의_질문은_조정용에_하나만_있다() {
        assertThat(NoGuessData.questions(QuestionSetName.TUNING))
                .filteredOn(q -> q.expectedStatus().equals("CONFLICT")).hasSize(1);
        assertThat(NoGuessData.questions(QuestionSetName.FINAL))
                .noneMatch(q -> q.expectedStatus().equals("CONFLICT"));
    }

    @Test
    void 두_문항_파일의_질문이_겹치지_않는다() {
        Function<Question, String> text = q -> q.question().replaceAll("[\\s\\p{Punct}]", "");
        assertThat(Stream.of(QuestionSetName.values())
                .flatMap(set -> NoGuessData.questions(set).stream())
                .map(text))
                .doesNotHaveDuplicates();
    }
}
