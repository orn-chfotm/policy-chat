package com.easypolicy.chat.service;

import com.easypolicy.ai.port.ChatPrompt;
import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.search.port.ChunkDocument;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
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

    // 구획 태그로 읽힐 수 있는 "<". 근거와 질문에 있으면 다른 글자로 바꾼다
    private static final Pattern BOUNDARY_OPEN = Pattern.compile(
            "<(?=[\\s\\p{Z}]*/?[\\s\\p{Z}]*(?:source|question))", Pattern.CASE_INSENSITIVE);

    private final String system;
    private final Map<String, Object> schema = schema();

    public PromptBuilder() {
        this(new ClassPathResource("prompts/chat-system.md"));
    }

    /**
     * @throws IllegalStateException 지침 파일이 없거나 비었을 때
     */
    PromptBuilder(Resource systemPrompt) {
        try {
            // 체크아웃 설정에 따라 모델 입력이 달라지지 않게 줄바꿈을 LF로 맞춘다
            this.system = systemPrompt.getContentAsString(StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new IllegalStateException("시스템 지침 파일을 읽을 수 없습니다.", e);
        }
        if (system.isBlank()) {
            throw new IllegalStateException("시스템 지침 파일이 비어 있습니다.");
        }
    }

    /**
     * @param chunks 근거. 순서대로 출처 ID {@code S1}, {@code S2}…를 붙인다
     */
    public ChatPrompt build(String question, List<ContextChunk> chunks) {
        StringBuilder user = new StringBuilder("<sources>\n");
        for (int i = 0; i < chunks.size(); i++) {
            ChunkDocument chunk = chunks.get(i).chunk();
            user.append("<source id=\"").append(sourceId(i)).append("\">\n");
            line(user, "상위 분류", String.join(" > ", chunk.categoryPath()));
            line(user, "제목", chunk.title());
            line(user, "조항 번호", chunk.clauseNo());
            line(user, "시행일", chunk.effectiveFrom() == null ? null : chunk.effectiveFrom().toString());
            user.append("본문:\n").append(escape(chunk.content())).append("\n</source>\n");
        }
        user.append("</sources>\n<question>\n").append(escape(question)).append("\n</question>");
        return new ChatPrompt(system, user.toString(), schema);
    }

    /** 근거 목록의 {@code index}번째(0부터) 청크의 출처 ID. */
    static String sourceId(int index) {
        return "S" + (index + 1);
    }

    private static void line(StringBuilder user, String name, String value) {
        if (value != null && !value.isBlank()) {
            user.append(name).append(": ").append(escape(value)).append('\n');
        }
    }

    private static String escape(String text) {
        return text == null ? "" : BOUNDARY_OPEN.matcher(text).replaceAll("‹");
    }

    // 모델은 속성 순서대로 답을 쓰므로 순서를 지키는 Map으로 만든다
    private static Map<String, Object> schema() {
        Map<String, Object> string = ordered("type", "string");
        Map<String, Object> evidence = ordered(
                "type", "object",
                "properties", ordered("sourceId", string, "quote", string),
                "required", List.of("sourceId", "quote"));
        Map<String, Object> strings = ordered("type", "array", "items", string);
        return ordered(
                "type", "object",
                "properties", ordered(
                        "questionTarget", strings,
                        "evidence", ordered("type", "array", "items", evidence),
                        "evidenceTarget", strings,
                        "result", ordered("type", "string",
                                "enum", Arrays.stream(AnswerStatus.values())
                                        .filter(status -> status != AnswerStatus.NEEDS_CONFIRMATION)
                                        .map(Enum::name)
                                        .toList()),
                        "candidates", strings,
                        "answer", string),
                "required", List.of("questionTarget", "evidence", "evidenceTarget", "result", "candidates", "answer"));
    }

    private static Map<String, Object> ordered(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }
}
