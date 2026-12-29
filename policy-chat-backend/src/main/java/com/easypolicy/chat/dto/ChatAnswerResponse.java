package com.easypolicy.chat.dto;

import java.time.LocalDate;
import java.util.List;

/** {@code POST /api/chat/query}의 답변 본문. SSE {@code result} 이벤트의 data다. */
public record ChatAnswerResponse(
        String requestId,
        AnswerStatus status,
        String answer,
        String message,
        List<Citation> citations,
        List<Choice> choices) {

    public static ChatAnswerResponse answered(String requestId, String answer, List<Citation> citations) {
        return new ChatAnswerResponse(requestId, AnswerStatus.ANSWERED, answer, null, citations, List.of());
    }

    public static ChatAnswerResponse noEvidence(String requestId) {
        return new ChatAnswerResponse(requestId, AnswerStatus.NO_EVIDENCE, null,
                AnswerStatus.NO_EVIDENCE.message(), List.of(), List.of());
    }

    public static ChatAnswerResponse conflict(String requestId, List<Citation> citations) {
        return new ChatAnswerResponse(requestId, AnswerStatus.CONFLICT, null,
                AnswerStatus.CONFLICT.message(), citations, List.of());
    }

    public static ChatAnswerResponse needsClarification(String requestId, List<Choice> choices) {
        return new ChatAnswerResponse(requestId, AnswerStatus.NEEDS_CLARIFICATION, null,
                AnswerStatus.NEEDS_CLARIFICATION.message(), List.of(), choices);
    }

    /** 출처 하나. */
    public record Citation(
            String id,
            Long postId,
            Long chunkId,
            String title,
            List<String> categoryPath,
            String clauseNo,
            LocalDate effectiveFrom,
            List<String> quotes,
            List<SourceFile> files,
            String content) {
    }

    /** 출처의 PDF 파일과 쪽. */
    public record SourceFile(Long fileId, String name, Integer pageStart, Integer pageEnd) {
    }

    /** 되묻기 선택지. */
    public record Choice(Long postId, Long chunkId, String label) {
    }
}
