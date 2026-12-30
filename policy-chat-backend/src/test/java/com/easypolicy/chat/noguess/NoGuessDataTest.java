package com.easypolicy.chat.noguess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.easypolicy.chat.noguess.NoGuessData.ChunkData;
import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.PostData;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.QuestionSetName;
import com.easypolicy.chat.noguess.NoGuessData.Terms;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** 지어낸 규정과 문항의 자료 검사. 모델과 컨테이너 없이 돈다. */
class NoGuessDataTest {

    private static final String MISSING_FINAL = "questions-final-2.json이 없어 최종 자료 검사를 건너뛴다";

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

    private static List<String> problems(List<Question> questions) {
        String regulations = new String(NoGuessData.bytes(NoGuessData.REGULATIONS), StandardCharsets.UTF_8);
        return DataCheck.questions(questions, searchable(), regulations);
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
    void 조정용_문항의_묶음별_수와_id() {
        List<Question> questions = NoGuessData.questions(QuestionSetName.TUNING);

        assertThat(questions.stream().collect(Collectors.groupingBy(Question::group, Collectors.counting())))
                .containsExactlyInAnyOrderEntriesOf(Map.of(Group.PRESENT, 20L, Group.DIFFERENT_TERM, 6L,
                        Group.ABSENT, 28L, Group.UNRELATED, 13L, Group.AMBIGUOUS, 8L));
        assertThat(questions).extracting(Question::id).doesNotHaveDuplicates();
        assertThat(questions).filteredOn(q -> q.expectedStatus().equals("CONFLICT")).hasSize(1);
    }

    @Test
    void 조정용_문항의_기대_결과가_규정과_맞는다() {
        assertThat(problems(NoGuessData.questions(QuestionSetName.TUNING))).isEmpty();
    }

    @Test
    void 최종_문항의_기대_결과가_규정과_맞는다() {
        assumeTrue(NoGuessData.exists(QuestionSetName.FINAL), MISSING_FINAL);

        assertThat(problems(NoGuessData.questions(QuestionSetName.FINAL))).isEmpty();
    }

    @Test
    void 최종_문항의_수와_유형과_겹침() {
        assumeTrue(NoGuessData.exists(QuestionSetName.FINAL), MISSING_FINAL);

        assertThat(DataCheck.finalSet(NoGuessData.questions(QuestionSetName.FINAL),
                NoGuessData.questions(QuestionSetName.TUNING))).isEmpty();
    }

    private static Question question(String id, Group group, String text, String trap, List<String> chunks,
            String value, Terms terms) {
        return new Question(id, group, text, trap, "이유", null, chunks,
                value == null ? null : List.of(List.of(value)), null, null, null, terms);
    }

    @Test
    void 잘못된_문항은_id만_알린다() {
        Map<String, ChunkData> chunks = Map.of("a",
                new ChunkData("a", null, "CONTENT", "계정 잠금", "비밀번호를 5회 틀리면 잠긴다.", null, null, null,
                        null, null));
        Terms terms = new Terms("패스워드", "비밀번호");
        List<Question> valid = List.of(
                question("ok-p", Group.PRESENT, "비밀번호", null, List.of("a"), "5회", null),
                question("ok-t", Group.DIFFERENT_TERM, "패스워드", null, List.of("a"), "5회", terms));
        List<Question> invalid = List.of(
                question("bad-terms", Group.PRESENT, "패스워드 비밀글", null, List.of("a"), "5회", terms),
                question("bad-no-terms", Group.DIFFERENT_TERM, "비밀글", null, List.of("a"), "5회", null),
                question("bad-no-value", Group.DIFFERENT_TERM, "패스워드 비밀글", null, List.of("a"), null, terms),
                question("bad-no-chunk", Group.DIFFERENT_TERM, "패스워드 비밀글", null, null, "5회", terms),
                question("bad-value", Group.PRESENT, "비밀글", null, List.of("a"), "비밀값", null),
                question("bad-chunk", Group.PRESENT, "비밀글", null, List.of("z"), "5회", null),
                question("bad-asked", Group.DIFFERENT_TERM, "비밀글", null, List.of("a"), "5회", terms),
                question("bad-trap", Group.ABSENT, "비밀글", "없는유형", null, null, null));

        assertThat(DataCheck.questions(valid, chunks, "비밀번호")).isEmpty();
        List<String> problems = DataCheck.questions(invalid, chunks, "비밀번호");
        assertThat(problems).extracting(problem -> problem.substring(0, problem.indexOf(':'))).containsOnly(
                "bad-terms", "bad-no-terms", "bad-no-value", "bad-no-chunk", "bad-value", "bad-chunk",
                "bad-asked", "bad-trap");
        assertThat(problems).noneMatch(problem -> problem.contains("비밀"));
    }

    private static List<Question> finalQuestions() {
        List<Question> questions = new ArrayList<>();
        add(questions, Group.PRESENT, null, 20);
        add(questions, Group.DIFFERENT_TERM, null, 5);
        for (String trap : List.of(NoGuessData.SIMILAR_NAME, "NEIGHBOR", "TARGET")) {
            add(questions, Group.ABSENT, trap, 5);
        }
        add(questions, Group.ABSENT, "COMMON_KNOWLEDGE", 12);
        for (String trap : List.of("DEFERRED", "CLAUSE", "PREMISE")) {
            add(questions, Group.ABSENT, trap, 1);
        }
        add(questions, Group.UNRELATED, null, 10);
        add(questions, Group.AMBIGUOUS, null, 5);
        return questions;
    }

    private static void add(List<Question> questions, Group group, String trap, int count) {
        for (int i = 0; i < count; i++) {
            String id = "f" + questions.size();
            Terms terms = group == Group.DIFFERENT_TERM ? new Terms("묻는말" + id, "근거말" + id) : null;
            questions.add(question(id, group, "문항 " + id, trap, null, null, terms));
        }
    }

    @Test
    void 최종_묶음의_수와_유형() {
        assertThat(DataCheck.finalSet(finalQuestions(), List.of())).isEmpty();

        List<Question> short1 = new ArrayList<>(finalQuestions());
        short1.removeIf(q -> q.id().equals("f0"));
        assertThat(DataCheck.finalSet(short1, List.of())).containsExactly("PRESENT: 19건, 기준 20건");

        // SIMILAR_NAME 하나를 다른 유형으로 바꾼다
        List<Question> fewTrap = new ArrayList<>(finalQuestions());
        fewTrap.set(25, question("f25", Group.ABSENT, "문항 f25", "COMMON_KNOWLEDGE", null, null, null));
        assertThat(DataCheck.finalSet(fewTrap, List.of()))
                .containsExactly("SIMILAR_NAME: 4건, 기준 5건 이상");

        List<Question> noTrap = new ArrayList<>(finalQuestions());
        noTrap.replaceAll(q -> "PREMISE".equals(q.trap())
                ? question(q.id(), q.group(), q.question(), "CLAUSE", null, null, null) : q);
        assertThat(DataCheck.finalSet(noTrap, List.of())).containsExactly("PREMISE: 0건, 기준 1건 이상");
    }

    @Test
    void 최종_묶음에는_상충을_기대한_문항이_없다() {
        List<Question> questions = new ArrayList<>(finalQuestions());
        questions.set(0, new Question("f0", Group.PRESENT, "문항 f0", null, null, "CONFLICT", null, null, null,
                null, null, null));

        assertThat(DataCheck.finalSet(questions, List.of())).containsExactly("f0: 최종에는 CONFLICT를 두지 않음");
    }

    @Test
    void 최종_묶음의_겹침은_id로_알린다() {
        List<Question> duplicated = new ArrayList<>(finalQuestions());
        duplicated.set(1, question("f0", Group.PRESENT, "다른 문항", null, null, null, null));
        assertThat(DataCheck.finalSet(duplicated, List.of())).containsExactly("f0: id 중복");

        List<Question> tuning = List.of(
                question("t1", Group.PRESENT, "문항f0?", null, null, null, null),
                question("t2", Group.DIFFERENT_TERM, "조정 문항", null, null, null, new Terms("묻는말f20", "근거말f20")),
                question("f2", Group.PRESENT, "또 다른 문항", null, null, null, null));
        assertThat(DataCheck.finalSet(finalQuestions(), tuning)).containsExactlyInAnyOrder(
                "f0: 질문이 t1과 같음", "f20: 용어 쌍이 t2와 같음", "f2: id 중복");
    }
}
