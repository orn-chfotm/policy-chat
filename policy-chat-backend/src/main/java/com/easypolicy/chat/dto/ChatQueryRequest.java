package com.easypolicy.chat.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** {@code POST /api/chat/query}의 요청. 이전 대화는 받지 않는다. */
public record ChatQueryRequest(
        @Schema(description = "질문. 앞뒤 공백은 빼고 처리한다", example = "휴가는 며칠 전에 신청하나요?")
        @NotBlank(message = "질문을 입력해주세요.")
        @Size(max = 500, message = "질문은 {max}자까지 입력할 수 있습니다.")
        String question,

        @Schema(description = "되묻기나 확인에서 고른 청크. 처음 묻는 질문에는 넣지 않는다")
        @Valid
        Selected selected) {

    public ChatQueryRequest {
        question = question == null ? null : question.strip(); // 공백을 뺀 값으로 검사한다
    }

    /** 되묻기나 확인에서 고른 청크. */
    public record Selected(
            @Schema(description = "게시글 id", example = "3")
            @NotNull(message = "게시글 id가 필요합니다.")
            @Positive(message = "게시글 id가 올바르지 않습니다.")
            Long postId,

            @Schema(description = "청크 id", example = "25")
            @NotNull(message = "청크 id가 필요합니다.")
            @Positive(message = "청크 id가 올바르지 않습니다.")
            Long chunkId,

            @Schema(description = "고른 선택지의 값. 없으면 false. true면 모델 없이 원문을 보인다", example = "false")
            Boolean sourceOnly) {

        public Selected {
            sourceOnly = sourceOnly != null && sourceOnly;
        }
    }
}
