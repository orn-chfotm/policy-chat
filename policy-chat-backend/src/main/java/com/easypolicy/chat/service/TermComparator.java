package com.easypolicy.chat.service;

import com.easypolicy.search.port.ChunkDocument;
import java.util.List;

/**
 * 질문의 용어와 근거의 용어를 문자열로만 비교한다(D-38). 상태가 없다.
 *
 * <p>용어가 "있다"는 것은 공백·문장 부호로 나눈 이어진 낱말들을 붙인 글이 용어와 정확히 같다는 뜻이다. 마지막 낱말은
 * 조사를 뗀 형태도 허용하고, 낱말의 일부만 같으면 없는 것이다. 코드가 고른 이름 낱말은 그 낱말을 포함해 질문에서 이어진
 * 낱말들을 붙인 글이 청크에 있어도 있는 것으로 본다.
 *
 * <p>질문과 청크 모두 문장 끝({@code .}, {@code ?}, {@code !}), 쉼표, 줄바꿈, 표의 칸({@code |})을 넘어 붙이지 않는다.
 * 상위 분류의 각 원소, 제목, 조항 번호, 본문도 서로 넘지 않는다. 숫자 사이의 {@code .}과 {@code ,}는 경계가 아니다.
 */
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
