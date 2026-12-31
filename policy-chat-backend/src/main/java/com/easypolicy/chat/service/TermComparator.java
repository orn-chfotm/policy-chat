package com.easypolicy.chat.service;

import com.easypolicy.search.port.ChunkDocument;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * 질문의 용어와 근거의 용어를 문자열로만 비교한다(D-38). 상태가 없다.
 *
 * <p>용어가 "있다"는 것은 공백·문장 부호로 나눈 이어진 낱말들을 붙인 글이 용어와 정확히 같다는 뜻이다. 마지막 낱말은
 * 조사나 하다·되다·받다를 뗀 형태도 허용하고, 그 밖에 낱말의 일부만 같으면 없는 것이다. 코드가 고른 이름 낱말은 그
 * 낱말을 포함해 질문에서 이어진 낱말들을 붙인 글이 청크에 있어도 있는 것으로 본다.
 *
 * <p>질문과 청크 모두 문장 끝({@code .}, {@code ?}, {@code !}), 쉼표, 줄바꿈, 표의 칸({@code |})을 넘어 붙이지 않는다.
 * 상위 분류의 각 원소, 제목, 조항 번호, 본문도 서로 넘지 않는다. 숫자 사이의 {@code .}과 {@code ,}는 경계가 아니다.
 */
final class TermComparator {

    // 낱말 끝에서 한 번만 뗀다. 겹조사는 따로 적는다
    private static final List<String> PARTICLES = List.of(
            "은", "는", "이", "가", "을", "를", "의", "에", "에서", "에게", "한테", "께", "으로", "로", "와", "과", "랑",
            "이랑", "도", "만", "부터", "까지", "보다", "마다", "처럼", "만큼", "조차", "이나", "나",
            "에는", "에도", "에서는", "에서도", "에게는", "에게도", "으로는", "로는", "까지는", "까지도", "부터는", "와는",
            "과는", "보다는", "이란", "란");

    // 하다·되다·받다의 활용. 앞에 두 글자 이상 남을 때만 뗀다. 낱말 전체가 같으면 앞 낱말과 띄어 쓴 것이다.
    // 두 글자 제한이 있어 "기한", "역할" 같은 명사는 떼지 않는다
    private static final List<String> PREDICATES = List.of(
            "하다", "한다", "합니다", "할", "한", "하는", "하면", "하려면", "하나요", "할까요", "해야", "하여야", "하여",
            "해서", "했을",
            "되다", "된다", "됩니다", "될", "된", "되는", "되면", "되려면", "되나요", "될까요", "돼야", "되어야", "되어",
            "돼서", "되어서", "됐을", "되었을",
            "받다", "받는다", "받습니다", "받을", "받은", "받는", "받으면", "받으려면", "받나요", "받을까요", "받아야",
            "받아", "받아서", "받았을");
    // 어느 규정에나 써서, 하다·되다·받다가 붙으면 이름 낱말에서 뺀다
    private static final Set<String> COMMON_STEMS = Set.of("지급", "지원", "인정");
    // "지하는"처럼 조사가 붙은 모양이 동사 활용과 겹치는 명사
    private static final Set<String> NOUNS_ENDING_IN_HA = Set.of("지하", "이하", "영하", "산하", "귀하", "부하");
    // "가면 되나요", "내야 하나요", "받게 되나요"의 앞 낱말은 명사가 아니라 동사 활용이다
    private static final List<String> CONNECTIVE_ENDINGS = List.of("면", "야", "게");

    // 아래 목록은 이름 낱말에서 빼는 것이다. 묻는 말, 단위, 일반 낱말은 조사를 뗀 형태도 뺀다
    private static final Set<String> QUESTION_WORDS = Set.of(
            "얼마", "얼마나", "몇", "며칠", "언제", "어디", "어떻게", "어떤", "어느", "무엇", "무슨", "뭐", "누가", "누구", "왜");
    private static final Set<String> UNIT_WORDS = Set.of("퍼센트", "사람당");
    private static final Set<String> GENERAL_WORDS = Set.of(
            "동안", "경우", "하루", "지금", "바로", "반드시", "다음", "이번", "모두", "금액", "날짜", "기간", "기한");
    // 조사를 뗀 형태도 뺀다
    private static final Set<String> BOUND_WORDS = Set.of("것", "때");
    // 낱말 자체이거나 SHORT_WORD_PARTICLES가 붙었을 때만 뺀다. "수도", "전과", "안과"처럼 다른 명사와 겹친다
    private static final Set<String> SHORT_WORDS = Set.of("수", "뒤", "후", "전", "안", "그", "내", "달", "시", "번");
    private static final List<String> SHORT_WORD_PARTICLES = List.of("에", "에는", "에서", "까지", "부터", "마다");
    // 낱말 전체가 같을 때만 뺀다. 조사를 떼고 보면 "한도"의 "한"처럼 이름 낱말까지 빠진다
    private static final Set<String> NUMBER_WORDS = Set.of("한", "두", "세", "네");
    private static final Set<String> VERB_WORDS = Set.of(
            "있는", "없는", "받은", "받을", "준", "해도");
    private static final List<String> VERB_ENDINGS = List.of(
            "하면", "되면", "려면", "으면", "해야", "해서", "하여", "나요", "가요", "까요", "했을", "었을", "았을", "렀을",
            "하는", "되는", "받는");
    // 숫자와 단위로만 된 낱말. "35톤"처럼 목록에 없는 단위는 이름 낱말로 남는다
    private static final Pattern NUMBER_WITH_UNIT = Pattern.compile(
            "\\p{Nd}[\\p{Nd}.,]*(?:(?:만|천|억)?원|년|개월|월|주|일|시간|시|분|번|회|명|인|개|건|km|m|퍼센트|인당|명당|사람당)");

    private static final String BOUNDARIES = ".?!,|\n\r．？！，。、";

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
        List<Segment> asked = segments(question);
        List<Segment> known = selected == null ? asked
                : Stream.concat(asked.stream(), header(selected).flatMap(text -> segments(text).stream())).toList();
        List<List<Segment>> chunks = cited.stream().map(TermComparator::chunkSegments).toList();
        List<String> questionTerms = questionTargets.stream().map(TermComparator::joined).toList();
        List<String> evidenceTerms = evidenceTargets.stream().map(TermComparator::joined).toList();

        // 1단계: 대상의 형식. 빈 값은 원문 검사보다 먼저 본다
        if (questionTerms.isEmpty() || evidenceTerms.isEmpty()
                || Stream.concat(questionTerms.stream(), evidenceTerms.stream()).anyMatch(String::isEmpty)) {
            return new Comparison(Outcome.INVALID, List.of());
        }
        // 2단계: 모델이 적은 대상이 원문에 있는지
        if (!questionTerms.stream().allMatch(term -> contains(known, term))
                || !evidenceTerms.stream().allMatch(term -> chunks.stream().anyMatch(chunk -> contains(chunk, term)))) {
            return new Comparison(Outcome.NOT_FOUND, List.of());
        }
        // 3단계: 질문의 대상과 이름 낱말이 청크 하나에 모두 있는지. 4단계: 근거의 대상이 질문에 있는지
        List<NameWord> names = nameWords(asked);
        boolean same = chunks.stream().anyMatch(chunk -> questionTerms.stream().allMatch(term -> contains(chunk, term))
                        && names.stream().allMatch(name -> contains(chunk, name)))
                && evidenceTerms.stream().allMatch(term -> contains(known, term));
        if (same) {
            return new Comparison(Outcome.SAME, List.of());
        }
        List<String> documentTerms = evidenceTerms.stream()
                .map(term -> chunks.stream().map(chunk -> find(chunk, term)).flatMap(Optional::stream)
                        .findFirst().orElseThrow())
                .distinct()
                .toList();
        return new Comparison(Outcome.DIFFERENT, documentTerms);
    }

    private static Stream<String> header(ChunkDocument chunk) {
        return Stream.concat(chunk.categoryPath().stream(), Stream.of(chunk.title(), chunk.clauseNo()));
    }

    private static List<Segment> chunkSegments(ChunkDocument chunk) {
        return Stream.concat(header(chunk), Stream.of(chunk.content()))
                .filter(Objects::nonNull)
                .flatMap(text -> segments(text).stream())
                .toList();
    }

    /** 글을 넘어 붙이지 않는 구간과 낱말로 나눈다. null은 빈 목록이다. */
    private static List<Segment> segments(String text) {
        List<Segment> segments = new ArrayList<>();
        if (text == null) {
            return segments;
        }
        List<Word> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < text.length(); i += Character.charCount(text.codePointAt(i))) {
            int c = text.codePointAt(i);
            boolean betweenDigits = digitAt(text, i - 1) && digitAt(text, i + 1);
            if (betweenDigits && (c == ',' || c == '，') && digitAt(text, i + 2) && digitAt(text, i + 3)
                    && !digitAt(text, i + 4)) {
                continue; // 천 단위 쉼표
            }
            if (Character.isLetterOrDigit(c) || betweenDigits && ".,．，".indexOf(c) >= 0) {
                for (int k = 0; k < Character.charCount(c); k++) {
                    word.append(text.charAt(i + k));
                    positions.add(i + k);
                }
                continue;
            }
            endWord(words, word, positions);
            if (BOUNDARIES.indexOf(c) >= 0) {
                endSegment(segments, text, words);
            }
        }
        endWord(words, word, positions);
        endSegment(segments, text, words);
        return segments;
    }

    private static boolean digitAt(String text, int index) {
        return index >= 0 && index < text.length() && Character.isDigit(text.charAt(index));
    }

    private static void endWord(List<Word> words, StringBuilder word, List<Integer> positions) {
        if (!word.isEmpty()) {
            words.add(new Word(word.toString(), List.copyOf(positions)));
            word.setLength(0);
            positions.clear();
        }
    }

    private static void endSegment(List<Segment> segments, String source, List<Word> words) {
        if (!words.isEmpty()) {
            segments.add(new Segment(source, List.copyOf(words)));
            words.clear();
        }
    }

    /** 공백과 문장 부호를 뺀 용어. 남는 글이 없으면 빈 문자열이며 어디에도 없는 것으로 본다. */
    private static String joined(String term) {
        return segments(term).stream()
                .flatMap(segment -> segment.words().stream())
                .map(Word::text)
                .collect(Collectors.joining());
    }

    // 낱말 자체와, 끝의 조사나 하다·되다·받다를 뗀 형태
    private static Stream<String> forms(String word) {
        return Stream.concat(particleForms(word), stem(word).stream());
    }

    private static Stream<String> particleForms(String word) {
        return Stream.concat(Stream.of(word), PARTICLES.stream()
                .filter(particle -> word.length() > particle.length() && word.endsWith(particle))
                .map(particle -> word.substring(0, word.length() - particle.length())));
    }

    /** 하다·되다·받다를 뗀 앞부분. 붙어 있지 않거나 한 글자만 남으면 빈 값이다. */
    private static Optional<String> stem(String word) {
        return PREDICATES.stream()
                .filter(predicate -> word.length() >= predicate.length() + 2 && word.endsWith(predicate))
                .map(predicate -> word.substring(0, word.length() - predicate.length()))
                .findFirst();
    }

    private static boolean contains(List<Segment> segments, String term) {
        return find(segments, term).isPresent();
    }

    /** {@code term}과 같은 이어진 낱말을 찾아 원문에서 잘라 낸다. */
    private static Optional<String> find(List<Segment> segments, String term) {
        if (term.isEmpty()) {
            return Optional.empty();
        }
        for (Segment segment : segments) {
            List<Word> words = segment.words();
            for (int start = 0; start < words.size(); start++) {
                String prefix = "";
                for (int end = start; end < words.size() && term.startsWith(prefix); end++) {
                    Word last = words.get(end);
                    String head = prefix;
                    Optional<String> form = forms(last.text()).filter(f -> term.equals(head + f)).findFirst();
                    if (form.isPresent()) {
                        return Optional.of(segment.source().substring(words.get(start).positions().getFirst(),
                                last.positions().get(form.get().length() - 1) + 1));
                    }
                    prefix = head + last.text();
                }
            }
        }
        return Optional.empty();
    }

    /** 조사나 하다·되다·받다가 붙은 낱말과 그 바로 앞 낱말 중 빼는 목록에 없는 것. 쉼표 앞의 낱말도 고른다. */
    private static List<NameWord> nameWords(List<Segment> question) {
        List<NameWord> words = question.stream()
                .flatMap(segment -> IntStream.range(0, segment.words().size())
                        .mapToObj(index -> new NameWord(segment.words(), index)))
                .toList();
        return IntStream.range(0, words.size())
                .filter(i -> attached(words.get(i).text())
                        || i + 1 < words.size() && picksPrevious(words.get(i).text(), words.get(i + 1).text()))
                .mapToObj(words::get)
                .filter(name -> !excluded(name.text()))
                .toList();
    }

    private static boolean attached(String word) {
        return forms(word).count() > 1;
    }

    // "가불 받으려면"처럼 띄어 쓴 하다·되다·받다도 앞 낱말을 고른다
    private static boolean picksPrevious(String previous, String word) {
        return PREDICATES.contains(word)
                ? CONNECTIVE_ENDINGS.stream().noneMatch(previous::endsWith)
                : attached(word);
    }

    private static boolean excluded(String word) {
        if (NUMBER_WORDS.contains(word) || VERB_WORDS.contains(word) || excludedShortWord(word)) {
            return true;
        }
        Optional<String> stem = stem(word);
        if (stem.isPresent()) {
            return COMMON_STEMS.contains(stem.get())
                    || particleForms(stem.get()).anyMatch(TermComparator::excludedForm);
        }
        boolean noun = particleForms(word).anyMatch(NOUNS_ENDING_IN_HA::contains);
        return particleForms(word).anyMatch(form -> excludedForm(form)
                || !noun && VERB_ENDINGS.stream().anyMatch(form::endsWith));
    }

    private static boolean excludedForm(String form) {
        return QUESTION_WORDS.contains(form) || UNIT_WORDS.contains(form) || GENERAL_WORDS.contains(form)
                || BOUND_WORDS.contains(form) || NUMBER_WITH_UNIT.matcher(form).matches();
    }

    private static boolean excludedShortWord(String word) {
        return SHORT_WORDS.contains(word) || SHORT_WORD_PARTICLES.stream().anyMatch(particle -> word.endsWith(particle)
                && SHORT_WORDS.contains(word.substring(0, word.length() - particle.length())));
    }

    // 이름 낱말을 포함해 질문에서 이어진 낱말들을 붙인 글 가운데 하나라도 있으면 된다.
    // 마지막 낱말에서 조사를 떼어 한 글자 제외 낱말이 되는 형태는 쓰지 않는다. "시도"가 "시"로 찾아지지 않는다
    private static boolean contains(List<Segment> chunk, NameWord name) {
        List<Word> words = name.segment();
        return IntStream.rangeClosed(0, name.index()).anyMatch(start -> IntStream.range(name.index(), words.size())
                .anyMatch(end -> {
                    String prefix = words.subList(start, end).stream().map(Word::text).collect(Collectors.joining());
                    String last = words.get(end).text();
                    return forms(last)
                            .filter(form -> form.equals(last)
                                    || !SHORT_WORDS.contains(form) && !BOUND_WORDS.contains(form))
                            .anyMatch(form -> contains(chunk, prefix + form));
                }));
    }

    /**
     * @param text 천 단위 쉼표를 뺀 낱말
     * @param positions {@code text}의 글자마다 원문에서의 위치
     */
    private record Word(String text, List<Integer> positions) {
    }

    private record Segment(String source, List<Word> words) {
    }

    private record NameWord(List<Word> segment, int index) {

        String text() {
            return segment.get(index).text();
        }
    }

    enum Outcome {
        /** 용어가 같아 답할 수 있다 */
        SAME,
        /** 모델이 적은 대상이 비었거나 빈 값이 있어 유보한다 */
        INVALID,
        /** 모델이 적은 대상이 질문이나 인용한 청크에 없어 사용자에게 확인한다 */
        NOT_FOUND,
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
