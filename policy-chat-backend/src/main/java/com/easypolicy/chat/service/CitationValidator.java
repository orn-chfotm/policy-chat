package com.easypolicy.chat.service;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.chat.dto.AnswerStatus;
import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.search.port.ChunkDocument;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 모델 출력의 코드 검사. 하나라도 어기면 답 전체를 버리고 {@code NO_EVIDENCE}로 판정한다. */
@Component
public class CitationValidator {

    private static final int MIN_CANDIDATES = 2;
    private static final int MAX_CANDIDATES = 4;
    private static final Verdict NO_EVIDENCE =
            new Verdict(AnswerStatus.NO_EVIDENCE, null, List.of(), List.of(), List.of(), List.of());

    // 뒤에 덧붙은 글과 중복 키는 어느 값이 답인지 알 수 없어 거절한다
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();

    // 답에 적힌 "[S1]", "[S1, S2]" 같은 출처 표시
    private static final Pattern SOURCE_MARKER = Pattern.compile("\\s*\\[\\s*S\\d+(?:\\s*,\\s*S\\d+)*+\\s*]");
    // 천 단위 쉼표가 있는 수나 이어진 숫자, 뒤에 붙은 점 숫자. "½", "①" 같은 숫자 문자는 글자 하나가 수다
    private static final Pattern NUMBER = Pattern.compile(
            "(?:(?:\\p{Nd}{1,3}(?:[,，]\\p{Nd}{3})++(?!\\p{Nd})|\\p{Nd}++)(?:[.．]\\p{Nd}++)*+)|[\\p{No}\\p{Nl}]");
    // 점으로 쓴 날짜. 연·월·일을 따로 비교한다
    private static final Pattern DOTTED_DATE = Pattern.compile("\\d{4}\\.\\d{1,2}\\.\\d{1,2}");

    /**
     * @param chunks 모델에 준 근거. 순서대로 출처 ID {@code S1}, {@code S2}…다
     * @param clarificationAllowed 고른 청크가 담긴 요청이면 false. 이때 되묻기는 {@code NO_EVIDENCE}다
     */
    public Verdict validate(ChatCompletion completion, List<ContextChunk> chunks, boolean clarificationAllowed) {
        if (!completion.complete()) {
            return NO_EVIDENCE;
        }
        Optional<Output> parsed = parse(completion.content());
        if (parsed.isEmpty()) {
            return NO_EVIDENCE;
        }
        Output output = parsed.get();
        Map<String, ChunkDocument> sources = new LinkedHashMap<>();
        for (int i = 0; i < chunks.size(); i++) {
            sources.put(PromptBuilder.sourceId(i), chunks.get(i).chunk());
        }
        // 결과 종류와 관계없이 낸 근거는 모두 맞아야 한다
        Map<String, Set<String>> quotes = new LinkedHashMap<>();
        for (Evidence evidence : output.evidence()) {
            ChunkDocument chunk = sources.get(evidence.sourceId());
            Optional<String> quote = chunk == null ? Optional.empty() : cut(chunk.content(), evidence.quote());
            if (quote.isEmpty()) {
                return NO_EVIDENCE;
            }
            quotes.computeIfAbsent(evidence.sourceId(), id -> new LinkedHashSet<>()).add(quote.get());
        }
        List<Cited> cited = quotes.entrySet().stream()
                .map(entry -> new Cited(entry.getKey(), sources.get(entry.getKey()), List.copyOf(entry.getValue())))
                .toList();
        return switch (output.result()) {
            case ANSWERED -> answered(output, cited);
            case CONFLICT -> cited.size() < 2 ? NO_EVIDENCE
                    : new Verdict(AnswerStatus.CONFLICT, null, cited, List.of(), List.of(), List.of());
            case NEEDS_CLARIFICATION -> clarificationAllowed
                    ? clarification(output.candidates(), sources)
                    : NO_EVIDENCE;
            case NO_EVIDENCE, NEEDS_CONFIRMATION -> NO_EVIDENCE; // 확인은 서버만 정한다
        };
    }

    private static Verdict answered(Output output, List<Cited> cited) {
        String answer = SOURCE_MARKER.matcher(output.answer()).replaceAll("").strip();
        if (cited.isEmpty() || answer.codePoints().noneMatch(Character::isLetterOrDigit)) {
            return NO_EVIDENCE;
        }
        // 시행일과 상위 분류의 숫자는 근거로 보지 않는다
        Set<String> known = cited.stream()
                .map(Cited::chunk)
                .flatMap(chunk -> Stream.of(chunk.title(), chunk.clauseNo(), chunk.content()))
                .flatMap(CitationValidator::numbers)
                .collect(Collectors.toSet());
        if (!numbers(answer).allMatch(known::contains)) {
            return NO_EVIDENCE;
        }
        return new Verdict(AnswerStatus.ANSWERED, answer, cited, List.of(), output.questionTarget(),
                output.evidenceTarget());
    }

    private static Verdict clarification(List<String> candidates, Map<String, ChunkDocument> sources) {
        Set<String> ids = new HashSet<>(candidates);
        List<ChunkDocument> chosen = sources.entrySet().stream()
                .filter(source -> ids.contains(source.getKey()))
                .map(Map.Entry::getValue)
                .limit(MAX_CANDIDATES)
                .toList();
        return chosen.size() < MIN_CANDIDATES ? NO_EVIDENCE
                : new Verdict(AnswerStatus.NEEDS_CLARIFICATION, null, List.of(), chosen, List.of(), List.of());
    }

    /** 공백과 줄바꿈 차이만 빼고 {@code quote}가 {@code content}에 있으면 원문에서 잘라 낸 글을 돌려준다. */
    private static Optional<String> cut(String content, String quote) {
        if (content == null) {
            return Optional.empty();
        }
        StringBuilder compact = new StringBuilder(content.length());
        int[] positions = new int[content.length()];
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (!isBlank(c)) {
                positions[compact.length()] = i;
                compact.append(c);
            }
        }
        StringBuilder wanted = new StringBuilder(quote.length());
        quote.chars().filter(c -> !isBlank(c)).forEach(c -> wanted.append((char) c));
        int start = wanted.isEmpty() ? -1 : compact.indexOf(wanted.toString());
        return start < 0 ? Optional.empty()
                : Optional.of(content.substring(positions[start], positions[start + wanted.length() - 1] + 1));
    }

    // NBSP와 전각 공백도 공백으로 본다
    private static boolean isBlank(int c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    /** 비교할 수 있게 정리한 수. 쉼표와 앞자리 0을 없애며, 길이에 제한이 없게 문자열로 다룬다. */
    private static Stream<String> numbers(String text) {
        if (text == null) {
            return Stream.empty();
        }
        return NUMBER.matcher(text).results().map(MatchResult::group).flatMap(token -> {
            String plain = plain(token);
            return DOTTED_DATE.matcher(plain).matches()
                    ? Arrays.stream(plain.split("\\.")).map(CitationValidator::stripZeros)
                    : Stream.of(stripZeros(plain));
        });
    }

    // 전각 숫자와 부호를 반각으로 바꾸고 천 단위 쉼표를 뺀다
    private static String plain(String token) {
        StringBuilder plain = new StringBuilder(token.length());
        token.codePoints().filter(c -> c != ',' && c != '，').forEach(c -> {
            if (c == '．') {
                plain.append('.');
            } else if (Character.isDigit(c)) {
                plain.append(Character.digit(c, 10));
            } else {
                plain.appendCodePoint(c);
            }
        });
        return plain.toString();
    }

    private static String stripZeros(String number) {
        int start = 0;
        while (start < number.length() - 1 && number.charAt(start) == '0' && number.charAt(start + 1) != '.') {
            start++;
        }
        return number.substring(start);
    }

    // 파싱 예외에는 모델 출력이 담길 수 있어 밖으로 넘기거나 남기지 않는다
    private static Optional<Output> parse(String content) {
        JsonNode root;
        try {
            root = JSON.readTree(content);
        } catch (JacksonException e) {
            return Optional.empty();
        }
        if (!root.isObject() || root.size() != 6) {
            return Optional.empty();
        }
        JsonNode result = root.path("result");
        JsonNode evidence = root.path("evidence");
        JsonNode answer = root.path("answer");
        Optional<List<String>> questionTarget = strings(root.path("questionTarget"));
        Optional<List<String>> evidenceTarget = strings(root.path("evidenceTarget"));
        Optional<List<String>> candidates = strings(root.path("candidates"));
        if (!result.isString() || !evidence.isArray() || !answer.isString() || questionTarget.isEmpty()
                || evidenceTarget.isEmpty() || candidates.isEmpty()) {
            return Optional.empty();
        }
        // 확인은 서버만 정하므로 모델이 내면 형식 위반이다
        Optional<AnswerStatus> status = Arrays.stream(AnswerStatus.values())
                .filter(value -> value != AnswerStatus.NEEDS_CONFIRMATION)
                .filter(value -> value.name().equals(result.stringValue()))
                .findFirst();
        if (status.isEmpty()) {
            return Optional.empty();
        }
        List<Evidence> evidences = new ArrayList<>();
        for (JsonNode item : evidence) {
            JsonNode sourceId = item.path("sourceId");
            JsonNode quote = item.path("quote");
            if (item.size() != 2 || !sourceId.isString() || !quote.isString()) {
                return Optional.empty();
            }
            evidences.add(new Evidence(sourceId.stringValue(), quote.stringValue()));
        }
        return Optional.of(new Output(questionTarget.get(), evidences, evidenceTarget.get(), status.get(),
                candidates.get(), answer.stringValue()));
    }

    // 문자열만 담은 배열이 아니면 빈 값
    private static Optional<List<String>> strings(JsonNode array) {
        if (!array.isArray()) {
            return Optional.empty();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : array) {
            if (!item.isString()) {
                return Optional.empty();
            }
            values.add(item.stringValue());
        }
        return Optional.of(values);
    }

    private record Output(List<String> questionTarget, List<Evidence> evidence, List<String> evidenceTarget,
            AnswerStatus result, List<String> candidates, String answer) {
    }

    private record Evidence(String sourceId, String quote) {
    }

    /**
     * 검사 결과.
     *
     * @param answer 출처 표시를 지운 답. {@code ANSWERED}가 아니면 null
     * @param cited {@code ANSWERED}와 {@code CONFLICT}의 출처. 청크마다 하나
     * @param candidates {@code NEEDS_CLARIFICATION}의 후보. 근거 순서
     * @param questionTargets {@code ANSWERED}에서 모델이 적은 질문의 대상. 원문에 있는지는 아직 확인하지 않았다
     * @param evidenceTargets {@code ANSWERED}에서 모델이 적은 근거의 대상. 위와 같다
     */
    public record Verdict(AnswerStatus status, String answer, List<Cited> cited, List<ChunkDocument> candidates,
            List<String> questionTargets, List<String> evidenceTargets) {

        public Verdict {
            cited = List.copyOf(cited);
            candidates = List.copyOf(candidates);
            questionTargets = List.copyOf(questionTargets);
            evidenceTargets = List.copyOf(evidenceTargets);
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
