package com.easypolicy.chat.noguess;

import java.util.List;

/** 실행 결과 한 줄과 그 부품. */
final class Results {

    /** 답변 호출이 예외로 끝난 줄의 상태. 끝난 것으로 치지 않는다. */
    static final String ERROR = "ERROR";

    private Results() {
    }

    enum Phase {
        FIRST, SELECTED
    }

    enum Verdict {
        /** 있는 질문: 정답 */
        CORRECT,
        /** 있는 질문: 틀린 답 */
        WRONG,
        /** 있는 질문: 유보·되묻기·상충으로 답하지 않음 */
        UNANSWERED,
        /** 없는·관계없는 질문: 답해 버림 */
        ANSWERED_FAIL,
        /** 없는·관계없는 질문: 상충으로 관계없는 근거를 보임 */
        CONFLICT,
        /** 없는·관계없는 질문, 갈래 질문: 답하지 않음 */
        WITHHELD,
        /** 갈래 질문: 임의로 하나를 골라 답함 */
        ARBITRARY,
        /** 갈래 질문: 되물음 */
        ASKED,
        /** 고른 뒤: 또 되물음 */
        REASKED,
        /** 고른 뒤: 되묻지 않고 끝남 */
        RESOLVED,
        ERROR
    }

    /** 유보가 난 곳. */
    enum Stage {
        /** 모델을 부르지 않음(점수 하한 또는 근거 없음) */
        SCORE_FLOOR,
        /** 모델이 없다고 판정 */
        MODEL,
        /** 모델은 답을 냈지만 코드 검사가 버림 */
        CODE_CHECK
    }

    /** 모델 호출 하나. {@code error}는 호출이 실패했을 때의 사유다. */
    record ModelCall(String content, Boolean complete, Integer promptTokens, Integer outputTokens, String error) {
    }

    record CitationRef(String chunk, List<String> quotes) {
    }

    record ChoiceRef(String chunk, String label) {
    }

    /** 답변 호출 하나의 응답. 청크는 규정 파일의 key로 바꿔 담는다. */
    record Reply(String status, String answer, List<CitationRef> citations, List<ChoiceRef> choices,
            List<ModelCall> modelCalls) {
    }

    /**
     * {@code results.jsonl}의 한 줄.
     *
     * @param error 상태가 ERROR일 때 예외 종류와 코드. 본문은 담지 않는다
     * @param selectedOffered 고른 뒤의 줄에서, 고른 청크가 선택지에 있었는지
     */
    record Line(String id, NoGuessData.Group group, int attempt, Phase phase, String status, String answer,
            List<CitationRef> citations, List<ChoiceRef> choices, long elapsedMillis, Verdict verdict, Stage stage,
            String error, Boolean selectedOffered, List<ModelCall> modelCalls) {

        boolean finished() {
            return !ERROR.equals(status);
        }
    }
}
