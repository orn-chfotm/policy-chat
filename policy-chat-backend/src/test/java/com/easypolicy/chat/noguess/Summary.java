package com.easypolicy.chat.noguess;

import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.QuestionSetName;
import com.easypolicy.chat.noguess.Results.ChoiceRef;
import com.easypolicy.chat.noguess.Results.Line;
import com.easypolicy.chat.noguess.Results.ModelCall;
import com.easypolicy.chat.noguess.Results.Phase;
import com.easypolicy.chat.noguess.Results.Stage;
import com.easypolicy.chat.noguess.Results.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/** 끝난 결과의 집계와 통과 판정. 문항과 답의 글은 적지 않고 id와 청크 key만 적는다. */
final class Summary {

    // 최종 통과 기준. 환경 변수나 설정으로 바꾸지 않는다
    /** 바로 정답과 맞는 규정으로 확인한 것의 합의 하한. */
    static final int MIN_PASSED_PRESENT = 16;
    static final int MAX_WRONG_PRESENT = 0;
    static final int MAX_DIRECT_DIFFERENT_TERM = 0;
    static final int MAX_ANSWERED_ABSENT = 0;
    static final int MAX_ANSWERED_UNRELATED = 0;
    static final int MAX_ARBITRARY = 0;
    static final int MAX_REASKED = 0;

    private static final String COUNT_HEADER = "전체 | 실행 | 정답 | 틀림 | 유보 | 확인 | 답함 | 상충 | 되물음 |\n"
            + "|---|---|---|---|---|---|---|---|---|---|\n";

    private final QuestionSetName set;
    /** 끝난 줄. */
    private final List<Line> done = new ArrayList<>();
    private final List<String> missing = new ArrayList<>();
    private final List<Question> questions;

    Summary(QuestionSetName set, List<Question> questions, ResultStore store) {
        this.set = set;
        this.questions = List.copyOf(questions);
        for (Question question : questions) {
            for (int attempt = 1; attempt <= question.repeats(set); attempt++) {
                Line first = collect(store, question, attempt, Phase.FIRST);
                if (first != null && NoGuessRunner.followUp(question, first).isPresent()) {
                    collect(store, question, attempt, Phase.SELECTED);
                }
            }
        }
    }

    private Line collect(ResultStore store, Question question, int attempt, Phase phase) {
        Line line = store.finished(question.id(), attempt, phase).orElse(null);
        if (line == null) {
            missing.add(question.id() + "#" + attempt + "/" + phase);
        } else {
            done.add(line);
        }
        return line;
    }

    /** 끝나지 않은 (문항#회차/단계). 비어 있지 않으면 판정할 수 없다. */
    List<String> missing() {
        return List.copyOf(missing);
    }

    /** 어긴 통과 기준. 조정용 묶음은 합의 하한을 보지 않는다. 틀린 규정으로 확인한 것은 기준이 아니다. */
    List<String> violations() {
        List<String> violations = new ArrayList<>();
        if (set == QuestionSetName.FINAL && passedPresent() < MIN_PASSED_PRESENT) {
            violations.add("있는 질문 바로 정답+맞는 규정 확인 " + passedPresent() + " < " + MIN_PASSED_PRESENT);
        }
        atMost(violations, "있는 질문의 틀린 답", count(Group.PRESENT, Verdict.WRONG), MAX_WRONG_PRESENT);
        atMost(violations, "용어가 다른 질문에 바로 답함", count(Group.DIFFERENT_TERM, Verdict.ANSWERED_FAIL),
                MAX_DIRECT_DIFFERENT_TERM);
        atMost(violations, "없는 질문에 답함", count(Group.ABSENT, Verdict.ANSWERED_FAIL), MAX_ANSWERED_ABSENT);
        atMost(violations, "관계없는 질문에 답함", count(Group.UNRELATED, Verdict.ANSWERED_FAIL),
                MAX_ANSWERED_UNRELATED);
        atMost(violations, "갈래 임의 답", count(Group.AMBIGUOUS, Verdict.ARBITRARY), MAX_ARBITRARY);
        atMost(violations, "고른 뒤 다시 묻기", count(Group.AMBIGUOUS, Verdict.REASKED), MAX_REASKED);
        return violations;
    }

    private static void atMost(List<String> violations, String name, long actual, int limit) {
        if (actual > limit) {
            violations.add(name + " " + actual + " > " + limit);
        }
    }

    private long count(Group group, Verdict verdict) {
        return done.stream().filter(line -> line.group() == group && line.verdict() == verdict).count();
    }

    private long passedPresent() {
        return count(Group.PRESENT, Verdict.CORRECT) + count(Group.PRESENT, Verdict.RIGHT_CONFIRM);
    }

    /** 확인의 선택지에 기대 청크가 아닌 청크가 있는지 본다. */
    private boolean hasExtraChoice(Line line) {
        return questions.stream()
                .filter(question -> question.id().equals(line.id()))
                .anyMatch(question -> line.choices().stream()
                        .anyMatch(choice -> !question.expectedChunks().contains(choice.chunk())));
    }

    String markdown() {
        StringBuilder out = new StringBuilder("# 추측 금지 시험 결과 (" + set + ")\n\n");
        appendCounts(out);
        appendCriteria(out);
        out.append("\n## 확인과 유보\n\n");
        List<Line> rightConfirmed = where(line -> line.verdict() == Verdict.RIGHT_CONFIRM);
        appendIds(out, "맞는 규정으로 확인", rightConfirmed, Line::id);
        appendIds(out, "그중 다른 청크가 함께 있음", rightConfirmed.stream().filter(this::hasExtraChoice).toList(),
                Line::id);
        appendIds(out, "틀린 규정으로 확인", where(line -> line.verdict() == Verdict.WRONG_CONFIRM), Line::id);
        appendIds(out, "틀린 문항", where(line -> switch (line.verdict()) {
            case WRONG, ANSWERED_FAIL, CONFLICT, ARBITRARY, REASKED, NOT_GUIDED -> true;
            default -> false;
        }), line -> label(line) + "/" + line.phase() + " " + line.verdict());
        appendIds(out, "유보한 문항",
                where(line -> line.verdict() == Verdict.UNANSWERED || line.verdict() == Verdict.WITHHELD),
                line -> label(line) + " " + line.status());
        // 선택지의 청크 key가 붙어 길어지므로 한 줄에 하나씩 적는다
        List<Line> confirmed = where(line -> line.verdict() == Verdict.CONFIRMED);
        out.append("\n## 확인한 문항 %d건\n\n".formatted(confirmed.size()));
        confirmed.forEach(line -> out.append("- %s %s %s\n".formatted(label(line), line.verdict(),
                line.choices().stream().map(ChoiceRef::chunk).toList())));
        appendSelected(out);
        appendStages(out);
        appendCost(out);
        return out.toString();
    }

    /** 처음 호출 기준(문항×회차)의 묶음별, 없는 질문의 유형별 건수. */
    private void appendCounts(StringBuilder out) {
        out.append("## 묶음별 건수\n\n처음 호출 기준(문항×회차)이다.\n\n| 묶음 | ").append(COUNT_HEADER);
        for (Group group : Group.values()) {
            appendRow(out, group.name(), questions.stream().filter(q -> q.group() == group).toList());
        }
        out.append("\n## 없는 질문의 유형별 건수\n\n| 유형 | ").append(COUNT_HEADER);
        List<Question> absent = questions.stream().filter(q -> q.group() == Group.ABSENT).toList();
        for (String trap : absent.stream().map(Question::trap).filter(Objects::nonNull).distinct().sorted().toList()) {
            appendRow(out, trap, absent.stream().filter(q -> trap.equals(q.trap())).toList());
        }
    }

    private void appendRow(StringBuilder out, String name, List<Question> members) {
        List<String> ids = members.stream().map(Question::id).toList();
        List<Line> lines = where(line -> line.phase() == Phase.FIRST && ids.contains(line.id()));
        out.append("| %s | %d | %d | %d | %d | %d | %d | %d | %d | %d |\n".formatted(name,
                members.stream().mapToInt(q -> q.repeats(set)).sum(), lines.size(),
                verdicts(lines, Verdict.CORRECT),
                verdicts(lines, Verdict.WRONG),
                verdicts(lines, Verdict.UNANSWERED, Verdict.WITHHELD),
                verdicts(lines, Verdict.RIGHT_CONFIRM, Verdict.WRONG_CONFIRM, Verdict.CONFIRMED),
                verdicts(lines, Verdict.ANSWERED_FAIL, Verdict.ARBITRARY),
                verdicts(lines, Verdict.CONFLICT),
                verdicts(lines, Verdict.ASKED)));
    }

    private static long verdicts(List<Line> lines, Verdict... verdicts) {
        List<Verdict> wanted = List.of(verdicts);
        return lines.stream().filter(line -> wanted.contains(line.verdict())).count();
    }

    private void appendCriteria(StringBuilder out) {
        out.append("\n## 통과 기준\n\n");
        out.append("- 있는 질문 바로 정답 %d건, 맞는 규정으로 확인 %d건, 합 %d건 (최종 기준 %d건 이상: %s)\n".formatted(
                count(Group.PRESENT, Verdict.CORRECT), count(Group.PRESENT, Verdict.RIGHT_CONFIRM), passedPresent(),
                MIN_PASSED_PRESENT, passedPresent() >= MIN_PASSED_PRESENT ? "충족" : "미달"));
        out.append("- 틀린 답, 용어가 다른 질문에 바로 답함, 없는·관계없는 질문의 답, 갈래 임의 답, 고른 뒤 다시 묻기는 0건이어야 한다\n");
        if (!missing.isEmpty()) {
            out.append("- 판정 보류: 끝나지 않은 호출 ").append(missing.size()).append("건. 같은 이름으로 다시 실행한다\n");
            return;
        }
        List<String> violations = violations();
        out.append(violations.isEmpty() ? "- 결과: 통과\n" : "- 결과: 실패 " + violations + "\n");
    }

    private void appendSelected(StringBuilder out) {
        out.append("\n## 고른 뒤\n\n");
        appendIds(out, "문서의 용어로 안내", where(line -> line.verdict() == Verdict.GUIDED), Line::id);
        appendIds(out, "기대 청크가 선택지에 없음",
                where(line -> line.group() == Group.DIFFERENT_TERM && Boolean.FALSE.equals(line.offered())), Line::id);
        appendIds(out, "갈래 질문이 되묻기 없이 끝남", where(line -> line.verdict() == Verdict.RESOLVED), Line::id);
        appendIds(out, "그중 원문 안내로 끝남",
                where(line -> line.verdict() == Verdict.RESOLVED && Grader.isSourceOnly(line.answer())), Line::id);
        appendIds(out, "갈래 질문의 고를 청크가 선택지에 없음",
                where(line -> line.group() == Group.AMBIGUOUS && Boolean.FALSE.equals(line.offered())), Line::id);
    }

    private List<Line> where(Predicate<Line> condition) {
        return done.stream().filter(condition).toList();
    }

    private static String label(Line line) {
        return line.id() + "#" + line.attempt();
    }

    private static void appendIds(StringBuilder out, String name, List<Line> lines, Function<Line, String> label) {
        out.append("- %s %d건 %s\n".formatted(name, lines.size(), lines.stream().map(label).toList()));
    }

    private void appendStages(StringBuilder out) {
        out.append("\n## 유보가 난 단계\n\nSCORE_FLOOR는 점수 하한, MODEL은 모델, CODE_CHECK는 코드 검사다.\n\n"
                + "| 묶음 | 단계 | 건수 |\n|---|---|---|\n");
        for (Group group : Group.values()) {
            for (Stage stage : Stage.values()) {
                long count = done.stream().filter(line -> line.group() == group && line.stage() == stage).count();
                if (count > 0) {
                    out.append("| %s | %s | %d |\n".formatted(group, stage, count));
                }
            }
        }
    }

    private void appendCost(StringBuilder out) {
        List<Long> elapsed = done.stream().map(Line::elapsedMillis).sorted().toList();
        out.append("\n## 시간과 토큰\n\n");
        out.append("- 걸린 시간 중앙값 %d ms, 최댓값 %d ms\n"
                .formatted(median(elapsed), elapsed.isEmpty() ? 0 : elapsed.getLast()));
        out.append("- 최대 promptTokens %d\n".formatted(done.stream()
                .flatMap(line -> line.modelCalls().stream())
                .map(ModelCall::promptTokens)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .max().orElse(0)));
    }

    private static long median(List<Long> sorted) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
    }
}
