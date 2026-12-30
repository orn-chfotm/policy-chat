package com.easypolicy.chat.service;

import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.search.port.ChunkDocument;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 되묻기와 확인의 선택지 이름을 검색 문서의 값으로 만든다. 모델이 쓴 글은 쓰지 않는다. */
final class ChoiceLabels {

    private static final String SEPARATOR = " · ";
    private static final int CONTENT_HEAD = 30;

    private ChoiceLabels() {
    }

    /**
     * {@code 상위 분류 > 제목 · 조항 번호 · 쪽} 형식이며 없는 값은 뺀다. 이름이 같으면 본문 앞 30자를 붙이고, 그래도 같으면
     * 순번을 붙인다.
     */
    static List<ChatAnswerResponse.Choice> of(List<ChunkDocument> chunks, boolean sourceOnly) {
        List<String> names = chunks.stream().map(ChoiceLabels::name).toList();
        Map<String, Long> nameCounts = count(names);
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            String name = names.get(i);
            labels.add(nameCounts.get(name) > 1 ? name + SEPARATOR + head(chunks.get(i).content()) : name);
        }
        Map<String, Long> labelCounts = count(labels);
        Map<String, Integer> seen = new HashMap<>();
        List<ChatAnswerResponse.Choice> choices = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            String label = labels.get(i);
            if (labelCounts.get(label) > 1) {
                label = label + " (" + seen.merge(label, 1, Integer::sum) + ")";
            }
            choices.add(new ChatAnswerResponse.Choice(chunks.get(i).postId(), chunks.get(i).chunkId(), label, sourceOnly));
        }
        return choices;
    }

    private static Map<String, Long> count(List<String> values) {
        return values.stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
    }

    private static String name(ChunkDocument chunk) {
        List<String> path = new ArrayList<>(chunk.categoryPath());
        path.add(chunk.title());
        StringBuilder name = new StringBuilder(String.join(" > ", path));
        if (chunk.clauseNo() != null) {
            name.append(SEPARATOR).append(chunk.clauseNo());
        }
        chunk.sourceAnchor().stream()
                .map(ChunkDocument.SourceAnchor::pageStart)
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresent(page -> name.append(SEPARATOR).append(page).append("쪽"));
        return name.toString();
    }

    private static String head(String content) {
        String text = content == null ? "" : content.strip().replaceAll("\\s+", " ");
        return text.codePointCount(0, text.length()) <= CONTENT_HEAD ? text
                : text.substring(0, text.offsetByCodePoints(0, CONTENT_HEAD));
    }
}
