package com.easypolicy.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * {@code POST /api/chat/query}의 답변 본문. SSE {@code result} 이벤트의 data다. 상태마다 정적 팩토리로 만든다. 상태와
 * 맞지 않는 조합은 만들 수 없다.
 */
public record ChatAnswerResponse(
        @Schema(description = "로그에서 요청을 찾는 식별자", example = "0b9f6c1e-5d0e-4a52-9a53-0c1c3b7f2a11")
        String requestId,
        @Schema(description = "답변 상태", example = "ANSWERED") AnswerStatus status,
        @Schema(description = "답. ANSWERED가 아니면 null", example = "연차휴가는 사용 3일 전까지 신청해야 합니다.")
        String answer,
        @Schema(description = "상태별 안내 문장. ANSWERED면 null") String message,
        @Schema(description = "출처. ANSWERED는 1개 이상, CONFLICT는 2개 이상, 그 밖에는 빈 목록")
        List<Citation> citations,
        @Schema(description = "되묻기 선택지. NEEDS_CLARIFICATION이면 2~4개, 그 밖에는 빈 목록") List<Choice> choices) {

    public ChatAnswerResponse {
        citations = List.copyOf(citations);
        choices = List.copyOf(choices);
        boolean valid = Objects.equals(message, status.message()) && switch (status) {
            case ANSWERED -> answer != null && !answer.isBlank() && !citations.isEmpty() && choices.isEmpty();
            case NO_EVIDENCE -> answer == null && citations.isEmpty() && choices.isEmpty();
            case CONFLICT -> answer == null && citations.size() >= 2 && choices.isEmpty();
            case NEEDS_CLARIFICATION ->
                    answer == null && citations.isEmpty() && choices.size() >= 2 && choices.size() <= 4;
        };
        if (!valid) {
            // 답과 근거는 로그에 남기지 않으므로 message에 값을 넣지 않는다
            throw new IllegalArgumentException("답변 상태 " + status + "의 형식에 맞지 않는다");
        }
    }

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

    /** 답변의 출처 하나. */
    public record Citation(
            @Schema(description = "이 답변 안의 출처 ID", example = "S1") String id,
            @Schema(description = "게시글 id", example = "3") Long postId,
            @Schema(description = "청크 id", example = "25") Long chunkId,
            @Schema(description = "청크 제목", example = "연차휴가") String title,
            @Schema(description = "상위 분류") List<String> categoryPath,
            @Schema(description = "조항 번호. 없으면 null", example = "제25조") String clauseNo,
            @Schema(description = "시행일. 없으면 null", example = "2026-01-01") LocalDate effectiveFrom,
            @Schema(description = "청크 원문에서 잘라 낸 근거 문장") List<String> quotes,
            @Schema(description = "PDF에서 만든 청크의 파일과 쪽. 직접 작성한 청크는 빈 목록") List<SourceFile> files,
            @Schema(description = "직접 작성한 청크의 본문 전체. PDF에서 만든 청크는 null") String content) {

        public Citation {
            categoryPath = List.copyOf(categoryPath);
            quotes = List.copyOf(quotes);
            files = List.copyOf(files);
        }
    }

    /** 출처의 PDF 파일과 쪽. */
    public record SourceFile(
            @Schema(description = "파일 id", example = "7") Long fileId,
            @Schema(description = "파일 이름", example = "휴가규정.pdf") String name,
            @Schema(description = "시작 쪽", example = "12") Integer pageStart,
            @Schema(description = "끝 쪽", example = "13") Integer pageEnd) {
    }

    /** 되묻기 선택지. 고르면 {@code postId}와 {@code chunkId}를 요청의 {@code selected}에 넣는다. */
    public record Choice(
            @Schema(description = "게시글 id", example = "3") Long postId,
            @Schema(description = "청크 id", example = "25") Long chunkId,
            @Schema(description = "서버가 만든 이름", example = "휴가규정 > 연차휴가 · 제25조 · 12쪽") String label) {
    }
}
