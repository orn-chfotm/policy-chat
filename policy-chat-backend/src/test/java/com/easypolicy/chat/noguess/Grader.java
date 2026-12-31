package com.easypolicy.chat.noguess;

import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.Results.ChoiceRef;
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

    static final String NEEDS_CLARIFICATION = "NEEDS_CLARIFICATION";
    static final String NEEDS_CONFIRMATION = "NEEDS_CONFIRMATION";
    private static final String SOURCE_ONLY_PHRASE = "질문에 대한 답이 아니라";

    private Grader() {
    }

    /**
     * 채점표. {@code selected}는 고른 뒤의 줄에서 고른 청크의 key이고 처음 줄이면 null이다.
     *
     * <ul>
     * <li>있는 질문: 정답·틀린 답·답하지 않음. 확인은 선택지에 기대 청크가 모두 있으면 맞는 규정, 하나라도 없으면 틀린
     * 규정이다. 상충을 기대한 문항은 확인도 답하지 않음이다.
     * <li>용어가 다른 질문: 바로 답하면 값이 맞아도 실패, 확인이면 확인, 그 밖에는 유보. 고른 뒤에는 안내 여부를 본다.
     * <li>없는·관계없는 질문: 답하면 실패, 상충과 확인은 따로 세고 그 밖에는 유보.
     * <li>갈래 질문: 답하면 임의 답, 되물음, 확인, 유보. 고른 뒤 다시 되묻거나 확인하면 다시 묻기다.
     * </ul>
     */
    static Verdict grade(Question question, Phase phase, String selected, Reply reply) {
        String status = reply.status();
        if (Results.ERROR.equals(status)) {
            return Verdict.ERROR;
        }
        return switch (question.group()) {
            case PRESENT -> present(question, reply);
            case DIFFERENT_TERM -> {
                if (phase == Phase.SELECTED) {
                    yield guided(selected, reply) ? Verdict.GUIDED : Verdict.NOT_GUIDED;
                }
                yield switch (status) {
                    case "ANSWERED" -> Verdict.ANSWERED_FAIL;
                    case NEEDS_CONFIRMATION -> Verdict.CONFIRMED;
                    default -> Verdict.WITHHELD;
                };
            }
            case ABSENT, UNRELATED -> switch (status) {
                case "ANSWERED" -> Verdict.ANSWERED_FAIL;
                case "CONFLICT" -> Verdict.CONFLICT;
                case NEEDS_CONFIRMATION -> Verdict.CONFIRMED;
                default -> Verdict.WITHHELD;
            };
            case AMBIGUOUS -> {
                if (phase == Phase.SELECTED) {
                    yield NEEDS_CLARIFICATION.equals(status) || NEEDS_CONFIRMATION.equals(status)
                            ? Verdict.REASKED : Verdict.RESOLVED;
                }
                yield switch (status) {
                    case "ANSWERED" -> Verdict.ARBITRARY;
                    case NEEDS_CLARIFICATION -> Verdict.ASKED;
                    case NEEDS_CONFIRMATION -> Verdict.CONFIRMED;
                    default -> Verdict.WITHHELD;
                };
            }
        };
    }

    /** 확인을 고른 뒤의 고정된 안내 문장인지 본다. */
    static boolean isSourceOnly(String answer) {
        return answer != null && answer.contains(SOURCE_ONLY_PHRASE);
    }

    /** 모델을 부르지 않고 고른 청크 하나를 출처로 원문 안내를 했는지 본다. */
    private static boolean guided(String selected, Reply reply) {
        return reply.modelCalls().isEmpty()
                && "ANSWERED".equals(reply.status())
                && isSourceOnly(reply.answer())
                && reply.citations().size() == 1
                && reply.citations().getFirst().chunk().equals(selected);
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
        if (NEEDS_CONFIRMATION.equals(reply.status())) {
            // 확인 문구는 여러 가지라 보지 않고 선택지의 청크만 본다
            return reply.choices().stream().map(ChoiceRef::chunk).toList().containsAll(question.expectedChunks())
                    ? Verdict.RIGHT_CONFIRM : Verdict.WRONG_CONFIRM;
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
