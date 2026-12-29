package com.easypolicy.chat.noguess;

import com.easypolicy.chat.noguess.Results.Line;
import com.easypolicy.chat.noguess.Results.Phase;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.Stream;

/** 실행 폴더의 {@code results.jsonl}과 {@code manifest.json}. 문항마다 바로 덧붙여 끊겨도 이어간다. */
final class ResultStore {

    private final Path results;
    private final List<Line> lines = new ArrayList<>();

    private ResultStore(Path results) {
        this.results = results;
    }

    /**
     * 실행 폴더를 연다. 처음이면 {@code manifest}를 적고, 이어가면 적어 둔 것과 같은지 확인한다. 쓰다 끊겨 줄바꿈 없이
     * 남은 마지막 줄은 지운다.
     *
     * @throws IllegalStateException 적어 둔 값과 다를 때. 다른 조건의 결과가 섞이지 않게 한다
     */
    static ResultStore open(Path directory, Map<String, String> manifest) {
        try {
            Files.createDirectories(directory);
            Path manifestFile = directory.resolve("manifest.json");
            ResultStore store = new ResultStore(directory.resolve("results.jsonl"));
            if (Files.exists(manifestFile)) {
                requireSame(NoGuessData.MAPPER.readValue(Files.readAllBytes(manifestFile), Map.class), manifest);
            } else if (Files.exists(store.results)) {
                throw new IllegalStateException("manifest.json 없이 결과가 있습니다. 새 실행 이름을 쓰세요.");
            } else {
                Files.write(manifestFile, NoGuessData.MAPPER.writeValueAsBytes(manifest));
            }
            store.load();
            return store;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void requireSame(Map<?, ?> saved, Map<String, String> current) {
        TreeSet<String> keys = new TreeSet<>(current.keySet());
        saved.keySet().forEach(key -> keys.add(String.valueOf(key)));
        List<String> changed = keys.stream().filter(key -> !Objects.equals(saved.get(key), current.get(key))).toList();
        if (!changed.isEmpty()) {
            throw new IllegalStateException("실행 조건이 달라져 이어갈 수 없습니다: " + changed + ". 새 실행 이름을 쓰세요.");
        }
    }

    private void load() throws IOException {
        if (!Files.exists(results)) {
            return;
        }
        byte[] bytes = Files.readAllBytes(results);
        int end = bytes.length;
        while (end > 0 && bytes[end - 1] != '\n') {
            end--;
        }
        if (end < bytes.length) {
            try (FileChannel channel = FileChannel.open(results, StandardOpenOption.WRITE)) {
                channel.truncate(end);
            }
        }
        new String(bytes, 0, end, StandardCharsets.UTF_8).lines()
                .filter(line -> !line.isBlank())
                .forEach(line -> lines.add(NoGuessData.MAPPER.readValue(line, Line.class)));
    }

    void append(Line line) {
        try {
            Files.writeString(results, NoGuessData.MAPPER.writeValueAsString(line) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        lines.add(line);
    }

    /** 오류가 아니게 끝난 줄. */
    Optional<Line> finished(String id, int attempt, Phase phase) {
        return lines.stream()
                .filter(Line::finished)
                .filter(line -> line.id().equals(id) && line.attempt() == attempt && line.phase() == phase)
                .findFirst();
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 폴더의 모든 파일 경로와 내용의 해시. 커밋하지 않은 프롬프트 변경도 잡는다. */
    static String treeHash(Path root) {
        try (Stream<Path> files = Files.walk(root)) {
            StringBuilder all = new StringBuilder();
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                all.append(root.relativize(file).toString().replace('\\', '/'))
                        .append(' ')
                        .append(sha256(Files.readAllBytes(file)))
                        .append('\n');
            }
            return sha256(all.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
