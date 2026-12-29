package com.easypolicy.chat.service;

import com.easypolicy.ai.port.ChatPrompt;
import com.easypolicy.chat.dto.ContextChunk;
import java.util.List;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * 시스템 지침, 근거, 질문, 답의 JSON schema로 모델 입력을 만든다. 지침 파일은 시작할 때 한 번 읽는다.
 *
 * <p>{@code user}의 형식은 다음과 같다. 없는 값의 줄은 뺀다. 본문과 질문에 같은 태그가 있어도 구획이 늘지 않게 한다.
 *
 * <pre>
 * &lt;sources&gt;
 * &lt;source id="S1"&gt;
 * 상위 분류: A &gt; B
 * 제목: ...
 * 조항 번호: ...
 * 시행일: 2026-01-01
 * 본문:
 * ...
 * &lt;/source&gt;
 * &lt;/sources&gt;
 * &lt;question&gt;
 * ...
 * &lt;/question&gt;
 * </pre>
 */
@Component
public class PromptBuilder {

    public PromptBuilder() {
        this(new ClassPathResource("prompts/chat-system.md"));
    }

    /**
     * @throws IllegalStateException 지침 파일이 없거나 비었을 때
     */
    PromptBuilder(Resource systemPrompt) {
        // 구현 단계에서 읽는다
    }

    /**
     * @param chunks 근거. 순서대로 출처 ID {@code S1}, {@code S2}…를 붙인다
     */
    public ChatPrompt build(String question, List<ContextChunk> chunks) {
        throw new UnsupportedOperationException("프롬프트 구성은 아직 구현하지 않았다");
    }
}
