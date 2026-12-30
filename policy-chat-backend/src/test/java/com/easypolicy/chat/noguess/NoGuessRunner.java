package com.easypolicy.chat.noguess;

import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.QuestionSetName;
import com.easypolicy.chat.noguess.Results.ChoiceRef;
import com.easypolicy.chat.noguess.Results.Line;
import com.easypolicy.chat.noguess.Results.Phase;
import com.easypolicy.chat.noguess.Results.Reply;
import com.easypolicy.global.error.exception.ApplicationException;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** 문항을 차례로 묻고 결과를 남긴다. 이미 끝난 (문항, 회차, 단계)는 건너뛴다. */
final class NoGuessRunner {

    /**
     * 답변 한 번. {@code selectedChunk}는 되묻기나 확인에서 고른 청크의 key이고 처음이면 null이다. {@code sourceOnly}는
     * 확인에서 골랐을 때 true이며 요청의 {@code selected.sourceOnly}로 보낸다.
     */
    interface Answerer {
        Reply answer(String question, String selectedChunk, boolean sourceOnly);

        /** 마지막 {@link #answer}의 모델 호출 기록. 답변이 실패해도 남긴다. */
        default List<Results.ModelCall> failedModelCalls() {
            return List.of();
        }
    }

    /** 고른 뒤의 호출에 넘길 청크. */
    record Selection(String chunk, boolean sourceOnly) {
    }

    private final ResultStore store;
    private final Answerer answerer;

    NoGuessRunner(ResultStore store, Answerer answerer) {
        this.store = store;
        this.answerer = answerer;
    }

    /**
     * 처음 결과에 이어 고를 것. 갈래 질문이 되물으면 {@code select}를 고른다. 용어가 다른 질문이 확인하면 선택지에 있는
     * 기대 청크를 고르고, 없으면 부르지 않는다. 그 밖의 확인은 고르지 않는다.
     */
    static Optional<Selection> followUp(Question question, Line first) {
        if (question.group() == Group.AMBIGUOUS && Grader.NEEDS_CLARIFICATION.equals(first.status())) {
            return Optional.of(new Selection(question.select(), false));
        }
        if (question.group() == Group.DIFFERENT_TERM && Grader.NEEDS_CONFIRMATION.equals(first.status())) {
            return question.expectedChunks().stream()
                    .filter(chunk -> offered(first.choices(), chunk))
                    .findFirst()
                    .map(chunk -> new Selection(chunk, true));
        }
        return Optional.empty();
    }

    private static boolean offered(List<ChoiceRef> choices, String chunk) {
        return choices.stream().anyMatch(choice -> choice.chunk().equals(chunk));
    }

    void run(QuestionSetName set, List<Question> questions) {
        for (Question question : questions) {
            for (int attempt = 1; attempt <= question.repeats(set); attempt++) {
                int current = attempt;
                Line first = store.finished(question.id(), current, Phase.FIRST)
                        .orElseGet(() -> ask(question, current, Phase.FIRST, null, null,
                                () -> answerer.answer(question.question(), null, false)));
                if (store.finished(question.id(), current, Phase.SELECTED).isEmpty()) {
                    followUp(question, first).ifPresent(selection -> ask(question, current, Phase.SELECTED,
                            selection.chunk(), first.choices(), () -> answerer.answer(question.question(),
                                    selection.chunk(), selection.sourceOnly())));
                }
            }
        }
    }

    private Line ask(Question question, int attempt, Phase phase, String selected, List<ChoiceRef> offeredChoices,
            Supplier<Reply> call) {
        long startedAt = System.nanoTime();
        Reply reply;
        String error = null;
        try {
            reply = call.get();
        } catch (RuntimeException e) {
            // message에는 본문이 섞일 수 있어 종류와 코드만 남긴다
            error = e instanceof ApplicationException failure
                    ? failure.getExceptionCode().getCode() : e.getClass().getSimpleName();
            reply = new Reply(Results.ERROR, null, List.of(), List.of(), answerer.failedModelCalls());
        }
        long elapsed = (System.nanoTime() - startedAt) / 1_000_000;
        Line line = new Line(question.id(), question.group(), attempt, phase, reply.status(), reply.answer(),
                reply.citations(), reply.choices(), elapsed, Grader.grade(question, phase, selected, reply),
                Grader.stage(reply.status(), reply.modelCalls()), error,
                offeredFlag(question, phase, selected, offeredChoices, reply), reply.modelCalls());
        store.append(line);
        return line;
    }

    private static Boolean offeredFlag(Question question, Phase phase, String selected,
            List<ChoiceRef> offeredChoices, Reply reply) {
        if (question.group() == Group.AMBIGUOUS && phase == Phase.SELECTED) {
            return offered(offeredChoices, selected);
        }
        if (question.group() == Group.DIFFERENT_TERM && phase == Phase.FIRST
                && Grader.NEEDS_CONFIRMATION.equals(reply.status())) {
            return question.expectedChunks().stream().anyMatch(chunk -> offered(reply.choices(), chunk));
        }
        return null;
    }
}
