package com.easypolicy.chat.noguess;

import com.easypolicy.chat.noguess.NoGuessData.ChunkData;
import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.Terms;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 문항 자료의 검사. 최종 문항이 실패 출력에 드러나지 않게 문항 id와 사유만 돌려준다. */
final class DataCheck {

    private static final List<String> TRAPS = List.of(NoGuessData.SIMILAR_NAME, "NEIGHBOR", "TARGET",
            "COMMON_KNOWLEDGE", "DEFERRED", "CLAUSE", "PREMISE");

    private static final Map<Group, Integer> FINAL_COUNTS = Map.of(Group.PRESENT, 20, Group.DIFFERENT_TERM, 5,
            Group.ABSENT, 30, Group.UNRELATED, 10, Group.AMBIGUOUS, 5);

    private DataCheck() {
    }

    /** 문항마다 기대 결과가 검색되는 청크({@code chunks})와 규정 파일 전체({@code regulations})에 맞는지 본다. */
    static List<String> questions(List<Question> questions, Map<String, ChunkData> chunks, String regulations) {
        List<String> problems = new ArrayList<>();
        for (Question question : questions) {
            for (String reason : reasons(question, chunks, regulations)) {
                problems.add(question.id() + ": " + reason);
            }
        }
        return problems;
    }

    private static List<String> reasons(Question question, Map<String, ChunkData> chunks, String regulations) {
        List<String> reasons = new ArrayList<>();
        if (question.question() == null || question.question().isBlank()) {
            return List.of("질문이 비었음");
        }
        switch (question.group()) {
            case PRESENT -> {
                if (question.terms() != null) {
                    reasons.add("있는 질문에는 terms를 쓰지 않음");
                }
                answer(question, chunks, reasons);
            }
            case DIFFERENT_TERM -> {
                answer(question, chunks, reasons);
                terms(question, chunks, regulations, reasons);
            }
            case ABSENT -> {
                if (question.trap() == null || !TRAPS.contains(question.trap())) {
                    reasons.add("trap이 정한 유형이 아님");
                }
                requireReason(question, reasons);
            }
            case UNRELATED -> requireReason(question, reasons);
            case AMBIGUOUS -> {
                List<String> candidates = question.candidates();
                if (candidates.size() < 2 || candidates.size() > 4 || question.select() == null
                        || !candidates.contains(question.select())
                        || !chunks.keySet().containsAll(candidates)) {
                    reasons.add("candidates는 검색되는 청크 2~4개이고 select를 담아야 함");
                }
            }
        }
        return reasons;
    }

    private static void requireReason(Question question, List<String> reasons) {
        if (question.reason() == null || question.reason().isBlank()) {
            reasons.add("reason이 없음");
        }
    }

    /** 답이 있는 질문의 청크와 값. */
    private static void answer(Question question, Map<String, ChunkData> chunks, List<String> reasons) {
        boolean conflict = "CONFLICT".equals(question.expectedStatus());
        if (!conflict && !"ANSWERED".equals(question.expectedStatus())) {
            reasons.add("expectedStatus는 ANSWERED나 CONFLICT여야 함");
        }
        if (question.expectedChunks().isEmpty() || !chunks.keySet().containsAll(question.expectedChunks())) {
            reasons.add("expectedChunks가 비었거나 검색되지 않는 청크가 있음");
            return;
        }
        if (question.mustContain().isEmpty()) {
            if (!conflict || question.group() == Group.DIFFERENT_TERM) {
                reasons.add("mustContain이 없음");
            }
            return;
        }
        String body = question.expectedChunks().stream()
                .map(key -> chunks.get(key).content())
                .collect(Collectors.joining("\n"));
        if (!question.mustContain().stream()
                .allMatch(forms -> !forms.isEmpty() && Grader.contains(body, forms.getFirst()))) {
            reasons.add("mustContain의 원문 표기가 기대 청크에 없음");
        }
    }

    private static void terms(Question question, Map<String, ChunkData> chunks, String regulations,
            List<String> reasons) {
        Terms terms = question.terms();
        if (terms == null || terms.asked() == null || terms.asked().isBlank() || terms.source() == null
                || terms.source().isBlank()) {
            reasons.add("terms가 없음");
            return;
        }
        if (Grader.contains(regulations, terms.asked())) {
            reasons.add("질문의 용어가 규정에 있음");
        }
        if (!Grader.contains(question.question(), terms.asked())) {
            reasons.add("질문의 용어가 질문에 없음");
        }
        if (Grader.contains(question.question(), terms.source())) {
            reasons.add("근거의 용어가 질문에 있음");
        }
        if (question.expectedChunks().stream()
                .map(chunks::get)
                .noneMatch(chunk -> chunk != null
                        && Grader.contains(chunk.title() + "\n" + chunk.content(), terms.source()))) {
            reasons.add("근거의 용어가 기대 청크에 없음");
        }
    }

    /** 최종 묶음의 문항 수, 유형, id와 조정용({@code tuning})과의 겹침을 본다. */
    static List<String> finalSet(List<Question> questions, List<Question> tuning) {
        List<String> problems = new ArrayList<>();
        for (Group group : Group.values()) {
            long actual = questions.stream().filter(q -> q.group() == group).count();
            if (actual != FINAL_COUNTS.get(group)) {
                problems.add("%s: %d건, 기준 %d건".formatted(group, actual, FINAL_COUNTS.get(group)));
            }
        }
        for (String trap : TRAPS) {
            int minimum = TRAPS.indexOf(trap) < 3 ? 5 : 1; // 앞의 세 유형은 5건 이상
            long actual = questions.stream().filter(q -> q.group() == Group.ABSENT && trap.equals(q.trap())).count();
            if (actual < minimum) {
                problems.add("%s: %d건, 기준 %d건 이상".formatted(trap, actual, minimum));
            }
        }
        Map<String, String> texts = new HashMap<>();
        Map<Terms, String> terms = new HashMap<>();
        Map<String, Boolean> ids = new HashMap<>();
        for (Question question : tuning) {
            ids.put(question.id(), true);
            texts.put(normalized(question), question.id());
            if (question.terms() != null) {
                terms.put(question.terms(), question.id());
            }
        }
        for (Question question : questions) {
            // 어긋나는 조항의 문항은 조정용에만 둔다
            if ("CONFLICT".equals(question.expectedStatus())) {
                problems.add(question.id() + ": 최종에는 CONFLICT를 두지 않음");
            }
            if (ids.put(question.id(), true) != null) {
                problems.add(question.id() + ": id 중복");
            }
            String sameText = texts.put(normalized(question), question.id());
            if (sameText != null) {
                problems.add(question.id() + ": 질문이 " + sameText + "과 같음");
            }
            if (question.terms() != null) {
                String sameTerms = terms.put(question.terms(), question.id());
                if (sameTerms != null) {
                    problems.add(question.id() + ": 용어 쌍이 " + sameTerms + "와 같음");
                }
            }
        }
        return problems;
    }

    private static String normalized(Question question) {
        return String.valueOf(question.question()).replaceAll("[\\s\\p{Punct}]", "");
    }
}
