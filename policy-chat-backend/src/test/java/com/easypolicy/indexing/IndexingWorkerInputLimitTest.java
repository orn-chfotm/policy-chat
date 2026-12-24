package com.easypolicy.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;

import com.easypolicy.ai.port.EmbeddingException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 임베딩 묶음, 입력 한도 초과, 묶음 시간 초과. */
@ExtendWith(OutputCaptureExtension.class)
class IndexingWorkerInputLimitTest extends IndexingWorkerTestSupport {

    private static final String OVER = "초과표식";
    private static final String PREFIX = "임베딩 모델의 입력 한도를 넘는 청크가 있습니다: ";
    private static final String SUFFIX = ". 글을 복제해 청크를 나눈 뒤 다시 승인하고 발행해주세요.";

    @Test
    void embedsLongestFirstInBatchesOfFour() throws Exception {
        String[] contents = descending(9);
        // 저장 순서는 짧은 것부터다
        List<String> reversed = new ArrayList<>(List.of(contents));
        Collections.reverse(reversed);
        long postId = postWith(createBoard(), contents(reversed.toArray(String[]::new)));

        long jobId = publishAndRun(postId);

        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS");
        assertThat(batchSizes()).containsExactly(4, 4, 1);
        List<Integer> lengths = batches.stream().flatMap(List::stream)
                .map(input -> input.length() - input.indexOf("본문: ")).toList();
        assertThat(lengths).isSortedAccordingTo(Comparator.reverseOrder()).doesNotHaveDuplicates();
    }

    @Test
    void sendsTimedOutBatchOneByOne() throws Exception {
        long postId = postWith(createBoard(), contents(descending(6)));
        doAnswer(invocation -> {
            List<String> inputs = invocation.getArgument(0);
            if (inputs.size() > 1) {
                batches.add(List.copyOf(inputs));
                throw new EmbeddingException(EmbeddingException.Reason.TIMEOUT, "시간 초과");
            }
            return vectorsFor(inputs);
        }).when(embeddingPort).embed(anyList());

        long jobId = publishAndRun(postId);

        assertThat(batchSizes()).containsExactly(4, 1, 1, 1, 1, 2, 1, 1);
        assertThat(jobRow(jobId)).containsEntry("state", "SUCCESS").containsEntry("processed", 6);
        assertThat(documentIds(postId)).hasSize(6);
    }

    @Test
    void collectsOverLimitChunksUntilCleanBatch(CapturedOutput output) throws Exception {
        long boardId = createBoard();
        long old = publishedPost(boardId);
        // 긴 순서로 1, 2, 5번째가 한도를 넘는다. 세 번째 묶음에는 없으므로 네 번째 묶음은 보내지 않는다
        long next = postWith(boardId, limited(16, 0, 1, 4));
        rejectOverLimit();

        long jobId = publishAndRun(next);

        assertThat(batchSizes()).containsExactly(4, 1, 1, 1, 1, 4, 1, 1, 1, 1, 4);
        assertThat(assertFailed(jobId)).isEqualTo(PREFIX + "조항 1, 조항 2, 조항 5" + SUFFIX);
        assertOldKept(boardId, old);
        assertThat(documentIds(next)).isEmpty();
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    void listsFiveTitlesAndCountsTheRest() throws Exception {
        long postId = postWith(createBoard(), limited(12, 0, 1, 2, 3, 4, 5, 6));
        rejectOverLimit();

        long jobId = publishAndRun(postId);

        assertThat(assertFailed(jobId))
                .isEqualTo(PREFIX + "조항 1, 조항 2, 조항 3, 조항 4, 조항 5 외 2개" + SUFFIX);
    }

    @Test
    void cutsLongTitlesAtFiftyCharactersWithinColumnLength() throws Exception {
        // 50자 뒤는 안내 문구에 없는 글자로 채워, 잘리지 않으면 드러나게 한다
        String[] nodes = IntStream.range(0, 7)
                .mapToObj(i -> chunk("k" + i, null, "CONTENT", i + "가".repeat(49) + "힣".repeat(150),
                        OVER + SECRET + " 규정 ".repeat(10 - i)))
                .toArray(String[]::new);
        long postId = postWith(createBoard(), nodes);
        rejectOverLimit();

        long jobId = publishAndRun(postId);

        String error = assertFailed(jobId);
        assertThat(error).startsWith(PREFIX).endsWith(" 외 2개" + SUFFIX).doesNotContain("힣");
        for (int i = 0; i < 5; i++) {
            assertThat(error).contains(i + "가".repeat(49));
        }
        assertThat(error).doesNotContain("5" + "가".repeat(49));
    }

    /** 긴 순서의 {@code over} 위치가 한도 초과 표식을 가진 본문. */
    private static String[] limited(int count, int... over) {
        String[] contents = new String[count];
        for (int i = 0; i < count; i++) {
            int index = i;
            String marker = IntStream.of(over).anyMatch(position -> position == index) ? OVER : "일반표식";
            contents[i] = marker + " " + SECRET + " " + "규정 ".repeat(count - i);
        }
        return contents(contents);
    }

    private void rejectOverLimit() {
        doAnswer(invocation -> {
            List<String> inputs = invocation.getArgument(0);
            if (inputs.stream().anyMatch(input -> input.contains(OVER))) {
                batches.add(List.copyOf(inputs));
                throw new EmbeddingException(EmbeddingException.Reason.INPUT_TOO_LONG, "한도 초과");
            }
            return vectorsFor(inputs);
        }).when(embeddingPort).embed(anyList());
    }
}
