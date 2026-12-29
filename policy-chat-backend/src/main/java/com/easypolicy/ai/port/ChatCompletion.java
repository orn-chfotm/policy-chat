package com.easypolicy.ai.port;

/**
 * 모델 출력.
 *
 * @param content 모델이 쓴 글. 생각 출력은 담지 않는다
 * @param complete 모델이 스스로 끝냈으면 true. 길이 제한 등으로 잘렸으면 false
 * @param promptTokens 입력 토큰 수. 모델 서버가 알려주지 않으면 null
 * @param outputTokens 출력 토큰 수. 모델 서버가 알려주지 않으면 null
 */
public record ChatCompletion(String content, boolean complete, Integer promptTokens, Integer outputTokens) {
}
