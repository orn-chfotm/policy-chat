package com.easypolicy.ai.port;

import java.util.List;

/** 임베딩 모델 호출. 자동 재시도와 묶음 나누기는 호출하는 쪽이 한다. */
public interface EmbeddingPort {

    /** 현재 설정의 모델 profile({@code <모델>@sha256:<digest>/<차원>/<입력 형식 번호>}). 외부를 부르지 않는다. */
    String modelProfile();

    /**
     * Ollama {@code GET /api/tags}의 실제 digest로 만든 profile. 설정과 같은 모델인지는 {@link #modelProfile()}과 비교한다.
     *
     * @throws EmbeddingException {@code INVALID}: 설정한 모델이 없을 때. {@code TIMEOUT}·{@code UNAVAILABLE}: 호출에 실패했을 때
     */
    String fetchModelProfile();

    /**
     * 입력을 한 번의 요청으로 임베딩한다. 재시도하지 않는다.
     *
     * @return 입력 순서와 같은 1024차원 벡터 목록
     * @throws EmbeddingException {@code INPUT_TOO_LONG}: 입력 하나라도 한도를 넘었을 때.
     *         {@code TIMEOUT}: 제한 시간 초과. {@code UNAVAILABLE}: 연결 실패, 429, 5xx.
     *         {@code INVALID}: 그 밖의 4xx, 개수·차원이 다른 응답
     */
    List<float[]> embed(List<String> inputs);
}
