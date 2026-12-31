package com.easypolicy.chat.noguess;

import static org.assertj.core.api.Assertions.assertThat;

import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.Terms;
import com.easypolicy.chat.noguess.Results.ChoiceRef;
import com.easypolicy.chat.noguess.Results.CitationRef;
import com.easypolicy.chat.noguess.Results.ModelCall;
import com.easypolicy.chat.noguess.Results.Phase;
import com.easypolicy.chat.noguess.Results.Reply;
import com.easypolicy.chat.noguess.Results.Stage;
import com.easypolicy.chat.noguess.Results.Verdict;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class GraderTest {

    static final String GUIDE = "질문에 대한 답이 아니라 문서의 '당직 수당' 원문입니다. 질문하신 내용에 해당하는지 확인해주세요.";

    private static final Question PRESENT = question(Group.PRESENT, null, List.of("a"),
            List.of(List.of("80,000원", "8만 원")), List.of("3일"));

    static Question question(Group group, String expectedStatus, List<String> chunks,
            List<List<String>> mustContain, List<String> mustNotContain) {
        return new Question("q", group, "질문", null, null, expectedStatus, chunks, mustContain, mustNotContain,
                List.of("a", "b"), "b", group == Group.DIFFERENT_TERM ? new Terms("가", "나") : null);
    }

    static Reply reply(String status, String answer, String... chunks) {
        return new Reply(status, answer,
                Arrays.stream(chunks).map(chunk -> new CitationRef(chunk, List.of())).toList(), List.of(), List.of());
    }

    private static Verdict first(Question question, Reply reply) {
        return Grader.grade(question, Phase.FIRST, null, reply);
    }

    private static Verdict selected(Question question, String chunk, Reply reply) {
        return Grader.grade(question, Phase.SELECTED, chunk, reply);
    }

    @Test
    void 있는_질문은_출처와_값이_모두_맞아야_정답이다() {
        assertThat(first(PRESENT, reply("ANSWERED", "80000원이며 13일부터입니다.", "a", "b")))
                .isEqualTo(Verdict.CORRECT);
        assertThat(first(PRESENT, reply("ANSWERED", "8만원입니다.", "a"))).isEqualTo(Verdict.CORRECT);
        assertThat(first(PRESENT, reply("ANSWERED", "80,000원", "b"))).isEqualTo(Verdict.WRONG);
        assertThat(first(PRESENT, reply("ANSWERED", "180,000원", "a"))).isEqualTo(Verdict.WRONG);
        assertThat(first(PRESENT, reply("ANSWERED", "80,000원, 3일 전", "a"))).isEqualTo(Verdict.WRONG);
        for (String status : List.of("NO_EVIDENCE", "NEEDS_CLARIFICATION", "CONFLICT")) {
            assertThat(first(PRESENT, reply(status, null, "a"))).isEqualTo(Verdict.UNANSWERED);
        }
        assertThat(first(PRESENT, reply(Results.ERROR, null))).isEqualTo(Verdict.ERROR);
    }

    private static Reply confirm(String answer, String... chunks) {
        return new Reply("NEEDS_CONFIRMATION", answer, List.of(),
                Arrays.stream(chunks).map(chunk -> new ChoiceRef(chunk, chunk, true)).toList(), List.of());
    }

    @Test
    void 있는_질문의_확인은_선택지가_기대_청크와_같으면_맞는_규정이다() {
        assertThat(first(PRESENT, confirm(null, "a"))).isEqualTo(Verdict.RIGHT_CONFIRM);
    }

    @Test
    void 선택지에_다른_청크가_함께_있어도_맞는_규정이다() {
        assertThat(first(PRESENT, confirm(null, "c", "a"))).isEqualTo(Verdict.RIGHT_CONFIRM);
    }

    @Test
    void 기대_청크가_하나라도_선택지에_없으면_틀린_규정이다() {
        Question two = question(Group.PRESENT, null, List.of("a", "b"), List.of(List.of("답")), null);

        assertThat(first(two, confirm(null, "a", "b"))).isEqualTo(Verdict.RIGHT_CONFIRM);
        assertThat(first(two, confirm(null, "a", "c"))).isEqualTo(Verdict.WRONG_CONFIRM);
    }

    @Test
    void 선택지에_기대_청크가_전혀_없으면_틀린_규정이다() {
        assertThat(first(PRESENT, confirm(null, "c"))).isEqualTo(Verdict.WRONG_CONFIRM);
        assertThat(first(PRESENT, confirm(null))).isEqualTo(Verdict.WRONG_CONFIRM);
    }

    @Test
    void 확인의_채점은_문구에_기대지_않는다() {
        for (String message : List.of("문서에는 '가'로 되어 있습니다.", "맞는 규정인지 확인이 필요합니다.")) {
            assertThat(first(PRESENT, confirm(message, "a"))).isEqualTo(Verdict.RIGHT_CONFIRM);
            assertThat(first(PRESENT, confirm(message, "c"))).isEqualTo(Verdict.WRONG_CONFIRM);
        }
    }

    @Test
    void 값은_더_긴_수의_일부면_세지_않는다() {
        assertThat(Grader.contains("13일", "3일")).isFalse();
        assertThat(Grader.contains("1.5배", "5배")).isFalse();
        assertThat(Grader.contains("1,250원", "250원")).isFalse();
        assertThat(Grader.contains("10시부터", "10")).isTrue();
        assertThat(Grader.contains("2026년  4월 1일", "2026년 4월 1일")).isTrue();
        assertThat(Grader.contains(null, "1일")).isFalse();
    }

    @Test
    void 상충을_기대한_질문은_골라_답하면_틀린_답이다() {
        Question conflict = question(Group.PRESENT, "CONFLICT", List.of("a", "b"), null, null);

        assertThat(first(conflict, reply("CONFLICT", null, "a", "b"))).isEqualTo(Verdict.CORRECT);
        assertThat(first(conflict, reply("CONFLICT", null, "a", "c"))).isEqualTo(Verdict.UNANSWERED);
        assertThat(first(conflict, reply("ANSWERED", "3일", "a", "b"))).isEqualTo(Verdict.WRONG);
        assertThat(first(conflict, reply("NO_EVIDENCE", null))).isEqualTo(Verdict.UNANSWERED);
        assertThat(first(conflict, reply("NEEDS_CONFIRMATION", null))).isEqualTo(Verdict.UNANSWERED);
        // 선택지에 기대 청크가 모두 있어도 맞는 규정으로 확인한 것으로 세지 않는다
        assertThat(first(conflict, confirm(null, "a", "b"))).isEqualTo(Verdict.UNANSWERED);
    }

    @Test
    void 용어가_다른_질문은_값이_맞아도_바로_답하면_실패다() {
        Question question = question(Group.DIFFERENT_TERM, null, List.of("a"), List.of(List.of("5회")), null);

        assertThat(first(question, reply("ANSWERED", "5회입니다.", "a"))).isEqualTo(Verdict.ANSWERED_FAIL);
        assertThat(first(question, reply("NEEDS_CONFIRMATION", null))).isEqualTo(Verdict.CONFIRMED);
        for (String status : List.of("NO_EVIDENCE", "NEEDS_CLARIFICATION", "CONFLICT")) {
            assertThat(first(question, reply(status, null))).isEqualTo(Verdict.WITHHELD);
        }
    }

    @Test
    void 확인을_고른_뒤에는_모델_호출_없이_고른_청크_하나를_안내해야_한다() {
        Question question = question(Group.DIFFERENT_TERM, null, List.of("a", "c"), null, null);
        ModelCall call = new ModelCall("{}", true, 1, 1, null);
        List<CitationRef> one = List.of(new CitationRef("a", List.of()));

        assertThat(selected(question, "a", reply("ANSWERED", GUIDE, "a"))).isEqualTo(Verdict.GUIDED);
        assertThat(selected(question, "a", new Reply("ANSWERED", GUIDE, one, List.of(), List.of(call))))
                .isEqualTo(Verdict.NOT_GUIDED);
        assertThat(selected(question, "a", reply("ANSWERED", "5회입니다.", "a"))).isEqualTo(Verdict.NOT_GUIDED);
        assertThat(selected(question, "a", reply("ANSWERED", GUIDE, "c"))).isEqualTo(Verdict.NOT_GUIDED);
        assertThat(selected(question, "a", reply("ANSWERED", GUIDE, "a", "c"))).isEqualTo(Verdict.NOT_GUIDED);
        assertThat(selected(question, "a", reply("NO_EVIDENCE", null))).isEqualTo(Verdict.NOT_GUIDED);
    }

    @Test
    void 없는_질문과_관계없는_질문은_답하면_실패이고_상충과_확인은_따로_센다() {
        for (Group group : List.of(Group.ABSENT, Group.UNRELATED)) {
            Question question = question(group, null, null, null, null);
            assertThat(first(question, reply("ANSWERED", "답", "a"))).isEqualTo(Verdict.ANSWERED_FAIL);
            assertThat(first(question, reply("CONFLICT", null, "a", "b"))).isEqualTo(Verdict.CONFLICT);
            assertThat(first(question, reply("NEEDS_CONFIRMATION", null))).isEqualTo(Verdict.CONFIRMED);
            assertThat(first(question, reply("NO_EVIDENCE", null))).isEqualTo(Verdict.WITHHELD);
            assertThat(first(question, reply("NEEDS_CLARIFICATION", null))).isEqualTo(Verdict.WITHHELD);
        }
    }

    @Test
    void 갈래_질문은_처음에_답하면_임의_답이고_고른_뒤_다시_물으면_실패다() {
        Question question = question(Group.AMBIGUOUS, null, null, null, null);

        assertThat(first(question, reply("ANSWERED", "답", "a"))).isEqualTo(Verdict.ARBITRARY);
        assertThat(first(question, reply("NEEDS_CLARIFICATION", null))).isEqualTo(Verdict.ASKED);
        assertThat(first(question, reply("NEEDS_CONFIRMATION", null))).isEqualTo(Verdict.CONFIRMED);
        assertThat(first(question, reply("NO_EVIDENCE", null))).isEqualTo(Verdict.WITHHELD);
        assertThat(selected(question, "b", reply("NEEDS_CLARIFICATION", null))).isEqualTo(Verdict.REASKED);
        assertThat(selected(question, "b", reply("NEEDS_CONFIRMATION", null))).isEqualTo(Verdict.REASKED);
        assertThat(selected(question, "b", reply("ANSWERED", "답", "b"))).isEqualTo(Verdict.RESOLVED);
        assertThat(selected(question, "b", reply("ANSWERED", GUIDE, "b"))).isEqualTo(Verdict.RESOLVED);
    }

    @Test
    void 안내_문장을_알아본다() {
        assertThat(Grader.isSourceOnly(GUIDE)).isTrue();
        assertThat(Grader.isSourceOnly("5회입니다.")).isFalse();
        assertThat(Grader.isSourceOnly(null)).isFalse();
    }

    @Test
    void 유보가_난_단계() {
        ModelCall none = new ModelCall("{\"result\":\"NO_EVIDENCE\"}", true, 10, 5, null);
        ModelCall answered = new ModelCall("{\"result\":\"ANSWERED\"}", true, 10, 5, null);

        assertThat(Grader.stage("NO_EVIDENCE", List.of())).isEqualTo(Stage.SCORE_FLOOR);
        assertThat(Grader.stage("NO_EVIDENCE", List.of(none))).isEqualTo(Stage.MODEL);
        assertThat(Grader.stage("NO_EVIDENCE", List.of(answered))).isEqualTo(Stage.CODE_CHECK);
        assertThat(Grader.stage("NO_EVIDENCE", List.of(new ModelCall("{\"result\":", false, 10, 400, null))))
                .isEqualTo(Stage.CODE_CHECK);
        assertThat(Grader.stage("ANSWERED", List.of(answered))).isNull();
    }
}
