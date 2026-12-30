package com.easypolicy.chat.service;

import com.easypolicy.search.port.ChunkDocument;
import java.util.List;

/** 질문의 용어와 근거의 용어를 문자열로만 비교한다(D-38). 상태가 없다. */
final class TermComparator {

    private TermComparator() {
    }

    /**
     * @param question 사용자의 질문
     * @param questionTargets 모델이 적은 질문의 대상
     * @param evidenceTargets 모델이 적은 근거의 대상
     * @param cited 인용한 청크
     * @param selected 되묻기에서 고른 청크. 그 상위 분류, 제목, 조항 번호는 질문에 있는 것으로 본다. 없으면 null
     */
    static Comparison compare(String question, List<String> questionTargets, List<String> evidenceTargets,
            List<ChunkDocument> cited, ChunkDocument selected) {
        throw new UnsupportedOperationException("구현 전");
    }

    enum Outcome {
        /** 용어가 같아 답할 수 있다 */
        SAME,
        /** 모델이 적은 대상이 형식이나 원문에 맞지 않아 유보한다 */
        INVALID,
        /** 용어가 달라 사용자에게 확인한다 */
        DIFFERENT
    }

    /**
     * @param documentTerms {@code DIFFERENT}일 때 근거의 대상을 인용한 청크 원문에서 잘라 낸 글. 중복은 없다. 그 밖에는
     *                      빈 목록
     */
    record Comparison(Outcome outcome, List<String> documentTerms) {
        Comparison {
            documentTerms = List.copyOf(documentTerms);
        }
    }
}
