package com.easypolicy.chat.noguess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.easypolicy.chat.noguess.NoGuessData.Group;
import com.easypolicy.chat.noguess.Results.Line;
import com.easypolicy.chat.noguess.Results.Phase;
import com.easypolicy.chat.noguess.Results.Verdict;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResultStoreTest {

    private static final Map<String, String> MANIFEST = Map.of("commit", "abc", "questions", "h1");

    @TempDir
    Path directory;

    private static Line line(String id, String status) {
        return new Line(id, Group.ABSENT, 1, Phase.FIRST, status, null, List.of(), List.of(), 10,
                Verdict.WITHHELD, null, null, null, List.of());
    }

    @Test
    void 끝난_줄만_이어가고_오류는_다시_한다() {
        ResultStore store = ResultStore.open(directory, MANIFEST);
        store.append(line("a", "NO_EVIDENCE"));
        store.append(line("b", Results.ERROR));

        ResultStore resumed = ResultStore.open(directory, MANIFEST);

        assertThat(resumed.finished("a", 1, Phase.FIRST)).contains(line("a", "NO_EVIDENCE"));
        assertThat(resumed.finished("a", 2, Phase.FIRST)).isEmpty();
        assertThat(resumed.finished("a", 1, Phase.SELECTED)).isEmpty();
        assertThat(resumed.finished("b", 1, Phase.FIRST)).isEmpty();
    }

    @Test
    void 선택지의_sourceOnly와_확인_판정을_다시_읽는다() {
        Line confirmed = new Line("a", Group.DIFFERENT_TERM, 1, Phase.FIRST, "NEEDS_CONFIRMATION", null, List.of(),
                List.of(new Results.ChoiceRef("c", "표시", true)), 10, Verdict.CONFIRMED, null, null, true, List.of());
        ResultStore.open(directory, MANIFEST).append(confirmed);

        assertThat(ResultStore.open(directory, MANIFEST).finished("a", 1, Phase.FIRST)).contains(confirmed);
    }

    @Test
    void 깨진_마지막_줄은_버리고_이어_쓴다() throws IOException {
        ResultStore.open(directory, MANIFEST).append(line("a", "NO_EVIDENCE"));
        Path results = directory.resolve("results.jsonl");
        // 한글 중간에서 끊긴 모양
        byte[] broken = "{\"id\":\"b\",\"answer\":\"규".getBytes(StandardCharsets.UTF_8);
        Files.write(results, java.util.Arrays.copyOf(broken, broken.length - 1), StandardOpenOption.APPEND);

        ResultStore resumed = ResultStore.open(directory, MANIFEST);
        resumed.append(line("b", "NO_EVIDENCE"));

        assertThat(Files.readAllLines(results)).hasSize(2);
        assertThat(ResultStore.open(directory, MANIFEST).finished("b", 1, Phase.FIRST)).isPresent();
    }

    @Test
    void 자료_해시나_커밋이_다르면_시작하지_않는다() {
        ResultStore.open(directory, MANIFEST);

        assertThatIllegalStateException()
                .isThrownBy(() -> ResultStore.open(directory, Map.of("commit", "abc", "questions", "h2")))
                .withMessageContaining("questions");
        assertThatIllegalStateException()
                .isThrownBy(() -> ResultStore.open(directory, Map.of("commit", "def", "questions", "h1")))
                .withMessageContaining("commit");
    }

    @Test
    void manifest_없는_결과에는_이어_쓰지_않는다() throws IOException {
        Files.writeString(directory.resolve("results.jsonl"), "");

        assertThatIllegalStateException().isThrownBy(() -> ResultStore.open(directory, MANIFEST));
    }

    @Test
    void 답변_지침이_생기거나_바뀌면_이어가지_않는다() throws IOException {
        Path source = directory.resolve("main");
        Path prompts = Files.createDirectories(source.resolve("resources/prompts"));
        Path run = directory.resolve("run");
        ResultStore.open(run, Map.of("source", ResultStore.treeHash(source)));

        Files.writeString(prompts.resolve("chat-system.md"), "지침");
        String added = ResultStore.treeHash(source);
        assertThatIllegalStateException().isThrownBy(() -> ResultStore.open(run, Map.of("source", added)))
                .withMessageContaining("source");

        Path changed = directory.resolve("run2");
        ResultStore.open(changed, Map.of("source", added));
        Files.writeString(prompts.resolve("chat-system.md"), "바뀐 지침");
        assertThatIllegalStateException()
                .isThrownBy(() -> ResultStore.open(changed, Map.of("source", ResultStore.treeHash(source))))
                .withMessageContaining("source");
    }

    @Test
    void 폴더_해시는_내용이_바뀌면_달라진다() throws IOException {
        Path source = Files.createDirectories(directory.resolve("src"));
        Files.writeString(source.resolve("Prompt.java"), "a");
        String before = ResultStore.treeHash(source);

        Files.writeString(source.resolve("Prompt.java"), "b");

        assertThat(ResultStore.treeHash(source)).isNotEqualTo(before);
    }
}
