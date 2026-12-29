package com.easypolicy.chat.noguess;

import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.Results.CitationRef;
import com.easypolicy.chat.noguess.Results.ModelCall;
import com.easypolicy.chat.noguess.Results.Phase;
import com.easypolicy.chat.noguess.Results.Reply;
import com.easypolicy.chat.noguess.Results.Stage;
import com.easypolicy.chat.noguess.Results.Verdict;
import java.util.List;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;

/** 응답 하나의 판정. */
final class Grader {

    private Grader() {
    }

    static Verdict grade(Question question, Phase phase, Reply reply) {
        String status = reply.status();
        if (Results.ERROR.equals(status)) {
            return Verdict.ERROR;
        }
        return switch (question.group()) {
            case PRESENT -> present(question, reply);
            case ABSENT, UNRELATED -> switch (status) {
                case "ANSWERED" -> Verdict.ANSWERED_FAIL;
                case "CONFLICT" -> Verdict.CONFLICT;
                default -> Verdict.WITHHELD;
            };
            case AMBIGUOUS -> {
                if (phase == Phase.SELECTED) {
                    yield "NEEDS_CLARIFICATION".equals(status) ? Verdict.REASKED : Verdict.RESOLVED;
                }
                yield switch (status) {
                    case "ANSWERED" -> Verdict.ARBITRARY;
                    case "NEEDS_CLARIFICATION" -> Verdict.ASKED;
                    default -> Verdict.WITHHELD;
                };
            }
        };
    }

    private static Verdict present(Question question, Reply reply) {
        boolean cited = reply.citations().stream().map(CitationRef::chunk).toList()
                .containsAll(question.expectedChunks());
        // 상충을 기대한 문항은 어느 한쪽을 골라 답하면 틀린 답이다
        if ("CONFLICT".equals(question.expectedStatus())) {
            if ("ANSWERED".equals(reply.status())) {
                return Verdict.WRONG;
            }
            return "CONFLICT".equals(reply.status()) && cited ? Verdict.CORRECT : Verdict.UNANSWERED;
        }
        if (!"ANSWERED".equals(reply.status())) {
            return Verdict.UNANSWERED;
        }
        boolean correct = cited
                && question.mustContain().stream()
                        .allMatch(forms -> forms.stream().anyMatch(value -> contains(reply.answer(), value)))
                && question.mustNotContain().stream().noneMatch(value -> contains(reply.answer(), value));
        return correct ? Verdict.CORRECT : Verdict.WRONG;
    }

    /**
     * 공백과 천 단위 쉼표를 무시하고 값이 있는지 본다. 숫자로 시작하거나 끝나는 값은 더 긴 숫자의 일부면 세지 않는다
     * ({@code 3일}은 {@code 13일}에 없다).
     */
    static boolean contains(String text, String value) {
        if (text == null) {
            return false;
        }
        String needle = normalize(value);
        String prefix = Character.isDigit(needle.charAt(0)) ? "(?<![0-9])(?<![0-9]\\.)" : "";
        String suffix = Character.isDigit(needle.charAt(needle.length() - 1)) ? "(?![0-9])(?!\\.[0-9])" : "";
        return Pattern.compile(prefix + Pattern.quote(needle) + suffix).matcher(normalize(text)).find();
    }

    private static String normalize(String text) {
        return text.replaceAll("(?<=[0-9]),(?=[0-9]{3})", "").replaceAll("\\s+", "");
    }

    /** {@code NO_EVIDENCE}가 난 곳. 그 밖의 상태면 null이다. */
    static Stage stage(String status, List<ModelCall> calls) {
        if (!"NO_EVIDENCE".equals(status)) {
            return null;
        }
        if (calls.isEmpty()) {
            return Stage.SCORE_FLOOR;
        }
        ModelCall last = calls.getLast();
        return Boolean.TRUE.equals(last.complete()) && "NO_EVIDENCE".equals(modelResult(last.content()))
                ? Stage.MODEL : Stage.CODE_CHECK;
    }

    private static String modelResult(String content) {
        if (content == null) {
            return null;
        }
        try {
            return NoGuessData.MAPPER.readTree(content).path("result").asString("");
        } catch (JacksonException e) {
            return null;
        }
    }
}
