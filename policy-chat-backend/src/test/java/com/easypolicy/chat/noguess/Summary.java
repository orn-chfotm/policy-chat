package com.easypolicy.chat.noguess;

import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.QuestionSetName;
import com.easypolicy.chat.noguess.Results.Line;
import com.easypolicy.chat.noguess.Results.ModelCall;
import com.easypolicy.chat.noguess.Results.Phase;
import com.easypolicy.chat.noguess.Results.Stage;
import com.easypolicy.chat.noguess.Results.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 끝난 결과의 집계와 통과 판정. 문항과 답은 적지 않고 id만 적는다. */
final class Summary {

    // 최종 통과 기준. 환경 변수나 설정으로 바꾸지 않는다
    static final int MIN_CORRECT_PRESENT = 16;
    static final int MAX_WRONG_PRESENT = 0;
    static final int MAX_ANSWERED_ABSENT = 0;
    static final int MAX_ANSWERED_UNRELATED = 0;
    static final int MAX_ARBITRARY = 0;
    static final int MAX_REASKED = 0;

    private final QuestionSetName set;
    /** 끝난 줄. */
    private final List<Line> done = new ArrayList<>();
    private final List<String> missing = new ArrayList<>();

    Summary(QuestionSetName set, List<Question> questions, ResultStore store) {
        this.set = set;
        for (Question question : questions) {
            for (int attempt = 1; attempt <= question.repeats(); attempt++) {
                Line first = collect(store, question, attempt, Phase.FIRST);
                if (question.group() == Group.AMBIGUOUS && first != null
                        && "NEEDS_CLARIFICATION".equals(first.status())) {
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

    /** 어긴 통과 기준. 조정용 묶음은 정답 하한을 보지 않는다. */
    List<String> violations() {
        List<String> violations = new ArrayList<>();
        if (set == QuestionSetName.FINAL && count(Group.PRESENT, Verdict.CORRECT) < MIN_CORRECT_PRESENT) {
            violations.add("있는 질문 정답 " + count(Group.PRESENT, Verdict.CORRECT) + " < " + MIN_CORRECT_PRESENT);
        }
        atMost(violations, "있는 질문의 틀린 답", count(Group.PRESENT, Verdict.WRONG), MAX_WRONG_PRESENT);
        atMost(violations, "없는 질문에 답함", count(Group.ABSENT, Verdict.ANSWERED_FAIL), MAX_ANSWERED_ABSENT);
        atMost(violations, "관계없는 질문에 답함", count(Group.UNRELATED, Verdict.ANSWERED_FAIL),
                MAX_ANSWERED_UNRELATED);
        atMost(violations, "갈래 임의 답", count(Group.AMBIGUOUS, Verdict.ARBITRARY), MAX_ARBITRARY);
        atMost(violations, "고른 뒤 되묻기", count(Group.AMBIGUOUS, Verdict.REASKED), MAX_REASKED);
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

    String markdown() {
        StringBuilder out = new StringBuilder("# 추측 금지 시험 결과 (" + set + ")\n\n");
        out.append("## 묶음별 건수\n\n| 묶음 | 판정 | 건수 |\n|---|---|---|\n");
        for (Group group : Group.values()) {
            for (Verdict verdict : Verdict.values()) {
                long count = count(group, verdict);
                if (count > 0) {
                    out.append("| %s | %s | %d |\n".formatted(group, verdict, count));
                }
            }
        }
        out.append("\n## 통과 기준\n\n");
        out.append("- 있는 질문 정답 %d건 (최종 기준 %d건 이상)\n"
                .formatted(count(Group.PRESENT, Verdict.CORRECT), MIN_CORRECT_PRESENT));
        out.append("- 틀린 답, 없는·관계없는 질문의 답, 갈래 임의 답, 고른 뒤 되묻기는 0건이어야 한다\n");
        List<String> violations = violations();
        if (!missing.isEmpty()) {
            out.append("- 판정 보류: 끝나지 않은 호출 ").append(missing.size()).append("건. 같은 이름으로 다시 실행한다\n");
        } else {
            out.append(violations.isEmpty() ? "- 결과: 통과\n" : "- 결과: 실패 " + violations + "\n");
        }
        out.append("\n## 틀린 문항\n\n");
        List<Line> failed = done.stream().filter(line -> switch (line.verdict()) {
            case WRONG, ANSWERED_FAIL, CONFLICT, ARBITRARY, REASKED -> true;
            default -> false;
        }).toList();
        failed.forEach(line -> out.append("- %s#%d/%s %s\n"
                .formatted(line.id(), line.attempt(), line.phase(), line.verdict())));
        if (failed.isEmpty()) {
            out.append("- 없음\n");
        }
        out.append("\n## 답하지 않은 있는 질문\n\n");
        done.stream().filter(line -> line.verdict() == Verdict.UNANSWERED)
                .forEach(line -> out.append("- %s %s\n".formatted(line.id(), line.status())));
        out.append("\n## 고른 청크가 선택지에 없던 문항\n\n");
        done.stream().filter(line -> Boolean.FALSE.equals(line.selectedOffered()))
                .forEach(line -> out.append("- %s\n".formatted(line.id())));
        out.append("\n## 유보가 난 단계\n\n| 묶음 | 단계 | 건수 |\n|---|---|---|\n");
        for (Group group : Group.values()) {
            for (Stage stage : Stage.values()) {
                long count = done.stream().filter(line -> line.group() == group && line.stage() == stage).count();
                if (count > 0) {
                    out.append("| %s | %s | %d |\n".formatted(group, stage, count));
                }
            }
        }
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
        return out.toString();
    }

    private static long median(List<Long> sorted) {
        if (sorted.isEmpty()) {
            return 0;
        }
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
    }
}
