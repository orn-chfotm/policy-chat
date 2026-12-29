package com.easypolicy.chat.service;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.search.port.ChunkDocument;
import java.util.List;
import org.springframework.stereotype.Component;

/** 모델 출력의 코드 검사. 하나라도 어기면 답 전체를 버리고 {@code NO_EVIDENCE}로 판정한다. */
@Component
public class CitationValidator {

    /**
     * @param chunks 모델에 준 근거. 순서대로 출처 ID {@code S1}, {@code S2}…다
     * @param clarificationAllowed 고른 청크가 담긴 요청이면 false. 이때 되묻기는 {@code NO_EVIDENCE}다
     */
    public Verdict validate(ChatCompletion completion, List<ContextChunk> chunks, boolean clarificationAllowed) {
        throw new UnsupportedOperationException("답변 검사는 아직 구현하지 않았다");
    }

    /**
     * 검사 결과.
     *
     * @param answer 출처 표시를 지운 답. {@code ANSWERED}가 아니면 null
     * @param cited {@code ANSWERED}와 {@code CONFLICT}의 출처. 청크마다 하나
     * @param candidates {@code NEEDS_CLARIFICATION}의 후보. 근거 순서
     */
    public record Verdict(AnswerStatus status, String answer, List<Cited> cited, List<ChunkDocument> candidates) {

        public Verdict {
            cited = List.copyOf(cited);
            candidates = List.copyOf(candidates);
        }
    }

    /**
     * 인용한 청크 하나.
     *
     * @param quotes 청크 원문에서 잘라 낸 근거 문장
     */
    public record Cited(String sourceId, ChunkDocument chunk, List<String> quotes) {

        public Cited {
            quotes = List.copyOf(quotes);
        }
    }
}
