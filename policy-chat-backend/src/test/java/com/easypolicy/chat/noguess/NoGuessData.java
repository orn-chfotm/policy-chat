package com.easypolicy.chat.noguess;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** 지어낸 규정과 문항. {@code src/test/resources/no-guess}의 JSON을 읽는다. */
final class NoGuessData {

    /** 오타 난 필드가 조용히 빠지지 않게 모르는 필드를 거부한다. */
    static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    static final String REGULATIONS = "regulations.json";

    private NoGuessData() {
    }

    enum Group {
        PRESENT, DIFFERENT_TERM, ABSENT, UNRELATED, AMBIGUOUS
    }

    /** 문항 묶음 파일. */
    enum QuestionSetName {
        TUNING("questions-tuning.json"), FINAL("questions-final-2.json");

        final String file;

        QuestionSetName(String file) {
            this.file = file;
        }
    }

    record Regulations(List<BoardData> boards) {
    }

    /** {@code posts}는 발행 순서다. 마지막 글이 활성 글이고 앞의 것은 과거 글이 된다. */
    record BoardData(String name, List<PostData> posts) {
    }

    record PostData(String key, String title, List<FileData> files, List<ChunkData> chunks,
            List<RelationData> relations) {
        PostData {
            relations = relations == null ? List.of() : relations;
        }
    }

    record FileData(String key, String name, Integer pages) {
    }

    /** {@code file}이 없으면 직접 작성한 청크다. */
    record ChunkData(String key, String parent, String type, String title, String content, String clauseNo,
            LocalDate effectiveFrom, LocalDate effectiveTo, String file, Integer page) {
    }

    record RelationData(String source, String target, String type) {
    }

    record QuestionFile(List<Question> questions) {
    }

    /**
     * 문항 하나. 청크는 규정 파일의 key로 가리킨다.
     *
     * @param trap 없는 질문의 유형
     * @param reason 문서에 답이 없는 까닭
     * @param expectedStatus 있는 질문의 기대 상태. 없으면 {@code ANSWERED}
     * @param expectedChunks 출처에 모두 있어야 하는 청크
     * @param mustContain 답에 모두 있어야 하는 값. 값마다 허용하는 표기의 목록이고 첫 번째가 원문 표기다
     * @param mustNotContain 답에 있으면 틀린 값
     * @param candidates 갈래 질문의 기대 후보
     * @param select 되묻기가 오면 고를 청크
     * @param terms {@code DIFFERENT_TERM} 문항의 용어 쌍. 그 밖에는 null
     */
    record Question(String id, Group group, String question, String trap, String reason, String expectedStatus,
            List<String> expectedChunks, List<List<String>> mustContain, List<String> mustNotContain,
            List<String> candidates, String select, Terms terms) {
        Question {
            expectedStatus = expectedStatus == null ? "ANSWERED" : expectedStatus;
            expectedChunks = expectedChunks == null ? List.of() : expectedChunks;
            mustContain = mustContain == null ? List.of() : mustContain;
            mustNotContain = mustNotContain == null ? List.of() : mustNotContain;
            candidates = candidates == null ? List.of() : candidates;
        }

        /** 최종의 없는 질문은 세 번 묻는다. 조정용은 temperature 0에서 3회 결과가 같아 한 번만 묻는다. */
        int repeats(QuestionSetName set) {
            return group == Group.ABSENT && set == QuestionSetName.FINAL ? 3 : 1;
        }
    }

    /** 같은 제도를 가리키는 질문의 용어({@code asked})와 근거의 용어({@code source}). */
    record Terms(String asked, String source) {
    }

    /** 이름은 비슷하지만 다른 제도를 묻는 없는 질문의 유형. */
    static final String SIMILAR_NAME = "SIMILAR_NAME";

    static Regulations regulations() {
        return read(REGULATIONS, Regulations.class);
    }

    static List<Question> questions(QuestionSetName set) {
        return read(set.file, QuestionFile.class).questions();
    }

    /** 문항 파일이 있는지. 최종 파일은 나중에 더해진다. */
    static boolean exists(QuestionSetName set) {
        return NoGuessData.class.getResource("/no-guess/" + set.file) != null;
    }

    static byte[] bytes(String file) {
        try (InputStream in = NoGuessData.class.getResourceAsStream("/no-guess/" + file)) {
            if (in == null) {
                throw new IllegalStateException("자료 파일이 없습니다: " + file);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static <T> T read(String file, Class<T> type) {
        return MAPPER.readValue(bytes(file), type);
    }
}
