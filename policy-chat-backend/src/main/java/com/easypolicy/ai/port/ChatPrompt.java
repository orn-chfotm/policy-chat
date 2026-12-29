package com.easypolicy.ai.port;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 모델 입력.
 *
 * @param system 시스템 지침
 * @param user 근거와 질문
 * @param schema 답의 JSON schema. 모델은 속성 순서대로 답을 쓰므로 순서를 지키는 Map({@link LinkedHashMap})을 넘긴다.
 *               안쪽 Map도 같다
 */
public record ChatPrompt(String system, String user, Map<String, Object> schema) {

    public ChatPrompt {
        // Map.copyOf는 순서를 섞는다
        schema = Collections.unmodifiableMap(new LinkedHashMap<>(schema));
    }
}
