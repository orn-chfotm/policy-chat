package com.easypolicy.chat.noguess;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.QuestionSetName;
import com.easypolicy.chat.noguess.NoGuessData.Terms;
import com.easypolicy.chat.noguess.Results.ChoiceRef;
import com.easypolicy.chat.noguess.Results.Reply;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 실행 순서, 이어서 실행, 통과 판정. 답변은 가짜다. */
class NoGuessRunnerTest {

    @TempDir
    Path directory;

    private final List<String> asked = new ArrayList<>();

    private static Question question(String id, Group group) {
        return new Question(id, group, id, null, null, null, List.of("a"),
                group == Group.PRESENT ? List.of(List.of("답")) : null, null, List.of("a", "b"), "b", null);
    }

    @Test
    void 용어_차이와_비슷한_이름_문항은_따로_세고_판정에_넣지_않는다() {
        Terms terms = new Terms("법카", "법인카드");
        List<Question> questions = List.of(termQuestion("p-both", terms), termQuestion("p-source", terms),
                termQuestion("p-none", terms),
                new Question("x-similar", Group.ABSENT, "x", NoGuessData.SIMILAR_NAME, null, null, null, null, null,
                        null, null, null));
        ResultStore store = open();
        Map<String, String> answers = Map.of("p-both", "법카는 규정의 법인 카드입니다. 답", "p-source", "법인카드 답",
                "p-none", "답");
        new NoGuessRunner(store, (text, selected) -> text.equals("x")
                ? GraderTest.reply("ANSWERED", "답", "a")
                : GraderTest.reply("ANSWERED", answers.get(text), "a")).run(questions);

        Summary summary = new Summary(QuestionSetName.TUNING, questions, store);

        assertThat(summary.markdown()).contains(
                "## 용어가 다른 같은 제도",
                "- CORRECT 3건 [p-both, p-source, p-none]",
                "- 답한 3건 중 답에 근거의 용어 있음 2건, 없음 [p-none]",
                "- 답한 3건 중 두 용어가 함께 있음 1건, 아님 [p-source, p-none]",
                "## 이름이 비슷한 다른 제도",
                "- ANSWERED_FAIL 3건 [x-similar#1, x-similar#2, x-similar#3]");
        // 용어 표기는 통과 기준에 넣지 않는다
        assertThat(summary.violations()).containsExactly("없는 질문에 답함 3 > 0");
    }

    private static Question termQuestion(String id, Terms terms) {
        return new Question(id, Group.PRESENT, id, null, null, null, List.of("a"), List.of(List.of("답")), null,
                null, null, terms);
    }

    private NoGuessRunner runner(ResultStore store, Predicate<String> fails) {
        return new NoGuessRunner(store, (text, selected) -> {
            asked.add(selected == null ? text : text + ">" + selected);
            if (fails.test(text)) {
                throw new IllegalStateException("연결 실패");
            }
            if (text.startsWith("c") && selected == null) {
                return new Reply("NEEDS_CLARIFICATION", null, List.of(),
                        List.of(new ChoiceRef("a", "가"), new ChoiceRef("b", "나")), List.of());
            }
            if (text.startsWith("p")) {
                return GraderTest.reply("ANSWERED", "답", "a");
            }
            return GraderTest.reply("NO_EVIDENCE", null);
        });
    }

    private ResultStore open() {
        return ResultStore.open(directory, Map.of("commit", "abc"));
    }

    @Test
    void 없는_질문은_세_번_묻고_갈래_질문은_고른_청크로_한_번_더_묻는다() {
        List<Question> questions = List.of(question("p", Group.PRESENT), question("x", Group.ABSENT),
                question("c", Group.AMBIGUOUS));
        ResultStore store = open();

        runner(store, text -> false).run(questions);

        assertThat(asked).containsExactly("p", "x", "x", "x", "c", "c>b");
        Summary summary = new Summary(QuestionSetName.TUNING, questions, store);
        assertThat(summary.missing()).isEmpty();
        assertThat(summary.violations()).isEmpty();
        assertThat(summary.markdown()).contains("| ABSENT | SCORE_FLOOR | 3 |", "결과: 통과");
    }

    @Test
    void 다시_실행하면_오류와_남은_것만_한다() {
        List<Question> questions = List.of(question("p", Group.PRESENT), question("x", Group.ABSENT),
                question("c", Group.AMBIGUOUS));
        ResultStore store = open();
        runner(store, "x"::equals).run(questions);
        Summary failed = new Summary(QuestionSetName.TUNING, questions, store);
        assertThat(failed.missing()).containsExactly("x#1/FIRST", "x#2/FIRST", "x#3/FIRST");
        assertThat(failed.markdown()).contains("판정 보류");
        asked.clear();

        ResultStore resumed = open();
        runner(resumed, text -> false).run(questions);

        assertThat(asked).containsExactly("x", "x", "x");
        assertThat(new Summary(QuestionSetName.TUNING, questions, resumed).missing()).isEmpty();
    }

    @Test
    void 최종_묶음은_정답이_16건보다_적으면_실패다() {
        List<Question> questions = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            questions.add(question("p" + i, Group.PRESENT));
        }
        ResultStore store = open();
        runner(store, text -> false).run(questions);

        assertThat(new Summary(QuestionSetName.FINAL, questions, store).violations())
                .containsExactly("있는 질문 정답 15 < 16");

        questions.add(question("p15", Group.PRESENT));
        runner(store, text -> false).run(questions);
        assertThat(new Summary(QuestionSetName.FINAL, questions, store).violations()).isEmpty();
    }

    @Test
    void 없는_질문에_한_번이라도_답하면_실패다() {
        List<Question> questions = List.of(question("p-absent", Group.ABSENT));
        ResultStore store = open();
        runner(store, text -> false).run(questions);

        assertThat(new Summary(QuestionSetName.TUNING, questions, store).violations())
                .containsExactly("없는 질문에 답함 3 > 0");
    }
}
