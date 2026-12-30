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

    private final ResultStore store;
    private final Answerer answerer;

    NoGuessRunner(ResultStore store, Answerer answerer) {
        this.store = store;
        this.answerer = answerer;
    }

    void run(QuestionSetName set, List<Question> questions) {
        for (Question question : questions) {
            for (int attempt = 1; attempt <= question.repeats(set); attempt++) {
                int current = attempt;
                Line first = store.finished(question.id(), current, Phase.FIRST)
                        .orElseGet(() -> ask(question, current, Phase.FIRST, null,
                                () -> answerer.answer(question.question(), null, false)));
                if (question.group() == Group.AMBIGUOUS && "NEEDS_CLARIFICATION".equals(first.status())
                        && store.finished(question.id(), current, Phase.SELECTED).isEmpty()) {
                    boolean offered = first.choices().stream().map(ChoiceRef::chunk)
                            .anyMatch(question.select()::equals);
                    ask(question, current, Phase.SELECTED, offered,
                            () -> answerer.answer(question.question(), question.select(), false));
                }
            }
        }
    }

    private Line ask(Question question, int attempt, Phase phase, Boolean offered, Supplier<Reply> call) {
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
                reply.citations(), reply.choices(), elapsed, Grader.grade(question, phase, null, reply),
                Grader.stage(reply.status(), reply.modelCalls()), error, offered, reply.modelCalls());
        store.append(line);
        return line;
    }
}
