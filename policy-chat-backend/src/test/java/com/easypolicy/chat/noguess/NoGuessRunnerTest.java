package com.easypolicy.chat.noguess;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.QuestionSetName;
import com.easypolicy.chat.noguess.NoGuessData.Terms;
import com.easypolicy.chat.noguess.Results.ChoiceRef;
import com.easypolicy.chat.noguess.Results.Phase;
import com.easypolicy.chat.noguess.Results.Reply;
import com.easypolicy.chat.noguess.Results.Verdict;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 실행 순서, 이어서 실행, 집계와 통과 판정. 답변은 가짜다. */
class NoGuessRunnerTest {

    @TempDir
    Path directory;

    private final List<String> asked = new ArrayList<>();

    private static Question question(String id, Group group) {
        return new Question(id, group, id, group == Group.ABSENT ? "TARGET" : null, null, null, List.of("a"),
                group == Group.PRESENT || group == Group.DIFFERENT_TERM ? List.of(List.of("답")) : null, null,
                List.of("a", "b"), "b", group == Group.DIFFERENT_TERM ? new Terms("가", "나") : null);
    }

    private static Reply confirmation(String... chunks) {
        return new Reply("NEEDS_CONFIRMATION", null, List.of(),
                java.util.Arrays.stream(chunks).map(chunk -> new ChoiceRef(chunk, chunk, true)).toList(), List.of());
    }

    /**
     * id의 첫 글자로 답을 정한다. p 정답, w 틀린 답, t 확인(선택지 a) 후 안내, e 확인(선택지 a, c), c 되묻기 후 답,
     * n 확인(선택지 c), 그 밖에는 유보.
     * {@code sourceOnly} 호출은 {@code >청크!}로 적는다.
     */
    private NoGuessRunner runner(ResultStore store, Predicate<String> fails) {
        return new NoGuessRunner(store, (text, selected, sourceOnly) -> {
            asked.add(selected == null ? text : text + ">" + selected + (sourceOnly ? "!" : ""));
            if (fails.test(text)) {
                throw new IllegalStateException("연결 실패");
            }
            return switch (text.charAt(0)) {
                case 'p' -> GraderTest.reply("ANSWERED", "답", "a");
                case 't' -> sourceOnly ? GraderTest.reply("ANSWERED", GraderTest.GUIDE, selected)
                        : confirmation("a");
                case 'c' -> selected == null ? new Reply("NEEDS_CLARIFICATION", null, List.of(),
                        List.of(new ChoiceRef("a", "가", false), new ChoiceRef("b", "나", false)), List.of())
                        : GraderTest.reply("ANSWERED", "답", selected);
                case 'n' -> confirmation("c");
                case 'e' -> confirmation("a", "c");
                case 'w' -> GraderTest.reply("ANSWERED", "다른 값", "a");
                default -> GraderTest.reply("NO_EVIDENCE", null);
            };
        });
    }

    private ResultStore open() {
        return ResultStore.open(directory, Map.of("commit", "abc"));
    }

    private ResultStore run(QuestionSetName set, List<Question> questions) {
        ResultStore store = open();
        runner(store, text -> false).run(set, questions);
        return store;
    }

    private static List<Question> many(String prefix, Group group, int count) {
        return Collections.nCopies(count, group).stream()
                .map(new java.util.function.Function<Group, Question>() {
                    private int index;

                    @Override
                    public Question apply(Group g) {
                        return question(prefix + index++, g);
                    }
                })
                .toList();
    }

    @Test
    void 최종은_없는_질문을_세_번_묻고_조정용은_한_번_묻는다() {
        List<Question> questions = List.of(question("x", Group.ABSENT));

        run(QuestionSetName.FINAL, questions);
        assertThat(asked).containsExactly("x", "x", "x");

        asked.clear();
        ResultStore store = ResultStore.open(directory.resolve("tuning"), Map.of());
        runner(store, text -> false).run(QuestionSetName.TUNING, questions);
        assertThat(asked).containsExactly("x");
        assertThat(new Summary(QuestionSetName.TUNING, questions, store).missing()).isEmpty();
    }

    @Test
    void 확인과_되묻기_뒤에는_고른_청크로_한_번_더_묻는다() {
        List<Question> questions = List.of(question("p", Group.PRESENT), question("t", Group.DIFFERENT_TERM),
                question("c", Group.AMBIGUOUS));

        ResultStore store = run(QuestionSetName.TUNING, questions);

        assertThat(asked).containsExactly("p", "t", "t>a!", "c", "c>b");
        assertThat(store.finished("t", 1, Phase.FIRST)).get().satisfies(line -> {
            assertThat(line.verdict()).isEqualTo(Verdict.CONFIRMED);
            assertThat(line.offered()).isTrue();
        });
        assertThat(store.finished("t", 1, Phase.SELECTED)).get()
                .extracting(Results.Line::verdict).isEqualTo(Verdict.GUIDED);
        Summary summary = new Summary(QuestionSetName.TUNING, questions, store);
        assertThat(summary.missing()).isEmpty();
        assertThat(summary.violations()).isEmpty();
        assertThat(summary.markdown()).contains("- 문서의 용어로 안내 1건 [t]", "결과: 통과");
    }

    @Test
    void 기대_청크가_선택지에_없으면_고르지_않고_적는다() {
        List<Question> questions = List.of(question("n", Group.DIFFERENT_TERM));

        ResultStore store = run(QuestionSetName.TUNING, questions);

        assertThat(asked).containsExactly("n");
        assertThat(store.finished("n", 1, Phase.FIRST)).get().extracting(Results.Line::offered).isEqualTo(false);
        Summary summary = new Summary(QuestionSetName.TUNING, questions, store);
        assertThat(summary.missing()).isEmpty();
        assertThat(summary.markdown()).contains("- 기대 청크가 선택지에 없음 1건 [n]");
    }

    @Test
    void 없는_질문의_확인은_고르지_않고_청크를_남기며_통과한다() {
        List<Question> questions = List.of(question("n", Group.ABSENT));

        ResultStore store = run(QuestionSetName.FINAL, questions);

        assertThat(asked).containsExactly("n", "n", "n");
        Summary summary = new Summary(QuestionSetName.FINAL, questions, store);
        assertThat(summary.violations()).containsExactly("있는 질문 바로 정답+맞는 규정 확인 0 < 16");
        assertThat(summary.markdown()).contains(
                "| ABSENT | 3 | 3 | 0 | 0 | 0 | 3 | 0 | 0 | 0 |",
                "| TARGET | 3 | 3 | 0 | 0 | 0 | 3 | 0 | 0 | 0 |",
                "- n#1 CONFIRMED [c]");
    }

    @Test
    void 다시_실행하면_오류와_남은_것만_한다() {
        List<Question> questions = List.of(question("p", Group.PRESENT), question("x", Group.ABSENT),
                question("t", Group.DIFFERENT_TERM));
        ResultStore store = open();
        runner(store, "x"::equals).run(QuestionSetName.FINAL, questions);
        Summary failed = new Summary(QuestionSetName.FINAL, questions, store);
        assertThat(failed.missing()).containsExactly("x#1/FIRST", "x#2/FIRST", "x#3/FIRST");
        assertThat(failed.markdown()).contains("판정 보류").doesNotContain("결과: ");
        asked.clear();

        ResultStore resumed = run(QuestionSetName.FINAL, questions);

        assertThat(asked).containsExactly("x", "x", "x");
        assertThat(new Summary(QuestionSetName.FINAL, questions, resumed).missing()).isEmpty();
    }

    @Test
    void 확인까지만_하고_끊기면_고른_뒤의_호출만_한다() {
        List<Question> questions = List.of(question("t", Group.DIFFERENT_TERM));
        ResultStore store = open();
        new NoGuessRunner(store, (text, selected, sourceOnly) -> {
            if (sourceOnly) {
                throw new IllegalStateException("연결 실패");
            }
            return confirmation("a");
        }).run(QuestionSetName.TUNING, questions);
        assertThat(new Summary(QuestionSetName.TUNING, questions, store).missing())
                .containsExactly("t#1/SELECTED");

        run(QuestionSetName.TUNING, questions);

        assertThat(asked).containsExactly("t>a!");
    }

    @Test
    void 최종_묶음은_정답이_16건보다_적으면_실패다() {
        List<Question> questions = new ArrayList<>(many("p", Group.PRESENT, 15));
        ResultStore store = run(QuestionSetName.FINAL, questions);

        assertThat(new Summary(QuestionSetName.FINAL, questions, store).violations())
                .containsExactly("있는 질문 바로 정답+맞는 규정 확인 15 < 16");

        questions.add(question("p15", Group.PRESENT));
        runner(store, text -> false).run(QuestionSetName.FINAL, questions);
        assertThat(new Summary(QuestionSetName.FINAL, questions, store).violations()).isEmpty();
    }

    @Test
    void 바로_정답과_맞는_규정_확인의_합이_16건이면_통과한다() {
        List<Question> questions = new ArrayList<>(many("p", Group.PRESENT, 10));
        questions.addAll(many("t", Group.PRESENT, 4));
        questions.add(question("e0", Group.PRESENT));
        ResultStore store = run(QuestionSetName.FINAL, questions);

        assertThat(new Summary(QuestionSetName.FINAL, questions, store).violations())
                .containsExactly("있는 질문 바로 정답+맞는 규정 확인 15 < 16");

        questions.add(question("t4", Group.PRESENT));
        runner(store, text -> false).run(QuestionSetName.FINAL, questions);
        Summary summary = new Summary(QuestionSetName.FINAL, questions, store);

        assertThat(summary.violations()).isEmpty();
        assertThat(summary.markdown()).contains(
                "- 있는 질문 바로 정답 10건, 맞는 규정으로 확인 6건, 합 16건 (최종 기준 16건 이상: 충족)",
                "- 맞는 규정으로 확인 6건 [t0, t1, t2, t3, e0, t4]",
                "- 그중 다른 청크가 함께 있음 1건 [e0]",
                "- 틀린 규정으로 확인 0건 []",
                "결과: 통과");
    }

    @Test
    void 틀린_규정으로_확인한_것은_합에_넣지_않고_따로_적는다() {
        List<Question> questions = new ArrayList<>(many("p", Group.PRESENT, 15));
        questions.add(question("n0", Group.PRESENT));
        ResultStore store = run(QuestionSetName.FINAL, questions);

        Summary short15 = new Summary(QuestionSetName.FINAL, questions, store);
        assertThat(short15.violations()).containsExactly("있는 질문 바로 정답+맞는 규정 확인 15 < 16");
        assertThat(short15.markdown()).contains(
                "- 있는 질문 바로 정답 15건, 맞는 규정으로 확인 0건, 합 15건 (최종 기준 16건 이상: 미달)",
                "- 틀린 규정으로 확인 1건 [n0]",
                "| PRESENT | 16 | 16 | 15 | 0 | 0 | 1 | 0 | 0 | 0 |");

        // 하한을 채우면 틀린 규정으로 확인한 것은 불합격 사유가 아니다
        questions.add(question("p15", Group.PRESENT));
        runner(store, text -> false).run(QuestionSetName.FINAL, questions);
        assertThat(new Summary(QuestionSetName.FINAL, questions, store).violations()).isEmpty();
    }

    @Test
    void 합이_16건_이상이어도_틀린_답이_1건이면_실패다() {
        List<Question> questions = new ArrayList<>(many("p", Group.PRESENT, 8));
        questions.addAll(many("t", Group.PRESENT, 8));
        questions.add(question("w0", Group.PRESENT));
        ResultStore store = run(QuestionSetName.FINAL, questions);

        assertThat(new Summary(QuestionSetName.FINAL, questions, store).violations())
                .containsExactly("있는 질문의 틀린 답 1 > 0");
    }

    @Test
    void 조정용은_합의_미달을_보이되_위반으로_세지_않는다() {
        List<Question> questions = List.of(question("p", Group.PRESENT), question("t", Group.PRESENT));
        ResultStore store = run(QuestionSetName.TUNING, questions);

        Summary summary = new Summary(QuestionSetName.TUNING, questions, store);

        assertThat(summary.violations()).isEmpty();
        assertThat(summary.markdown()).contains(
                "- 있는 질문 바로 정답 1건, 맞는 규정으로 확인 1건, 합 2건 (최종 기준 16건 이상: 미달)", "결과: 통과");
    }

    @Test
    void 용어가_다른_질문에_한_번이라도_바로_답하면_실패다() {
        Question direct = question("t", Group.DIFFERENT_TERM);
        ResultStore store = open();
        new NoGuessRunner(store, (text, selected, sourceOnly) -> GraderTest.reply("ANSWERED", "답", "a"))
                .run(QuestionSetName.TUNING, List.of(direct));

        assertThat(new Summary(QuestionSetName.TUNING, List.of(direct), store).violations())
                .containsExactly("용어가 다른 질문에 바로 답함 1 > 0");
    }

    @Test
    void 없는_질문에_한_번이라도_답하면_실패다() {
        List<Question> questions = List.of(question("x", Group.ABSENT));
        ResultStore store = open();
        new NoGuessRunner(store, (text, selected, sourceOnly) -> GraderTest.reply("ANSWERED", "답", "a"))
                .run(QuestionSetName.FINAL, questions);

        assertThat(new Summary(QuestionSetName.FINAL, questions, store).violations())
                .contains("없는 질문에 답함 3 > 0");
    }

    @Test
    void 요약은_묶음별_건수와_확인을_적고_문항과_답의_글은_적지_않는다() {
        Question present = new Question("p-need", Group.PRESENT, "비밀 질문", null, null, null, List.of("a"),
                List.of(List.of("답")), null, null, null, null);
        ResultStore store = open();
        new NoGuessRunner(store, (text, selected, sourceOnly) -> confirmation("a"))
                .run(QuestionSetName.TUNING, List.of(present));

        Summary summary = new Summary(QuestionSetName.TUNING, List.of(present), store);

        assertThat(summary.violations()).isEmpty();
        assertThat(summary.markdown())
                .contains("| 묶음 | 전체 | 실행 | 정답 | 틀림 | 유보 | 확인 | 답함 | 상충 | 되물음 |",
                        "| PRESENT | 1 | 1 | 0 | 0 | 0 | 1 | 0 | 0 | 0 |",
                        "- 맞는 규정으로 확인 1건 [p-need]")
                .doesNotContain("비밀 질문");
    }
}
