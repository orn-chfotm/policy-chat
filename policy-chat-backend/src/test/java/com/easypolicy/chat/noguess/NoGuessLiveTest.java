package com.easypolicy.chat.noguess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.easypolicy.ApiTest;
import com.easypolicy.ElasticsearchTestConfiguration;
import com.easypolicy.ai.adapter.ChatModelProperties;
import com.easypolicy.ai.adapter.EmbeddingProperties;
import com.easypolicy.ai.port.ChatPort;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ContextChunk;
import com.easypolicy.chat.dto.RetrievedContext;
import com.easypolicy.chat.noguess.NoGuessData.BoardData;
import com.easypolicy.chat.noguess.NoGuessData.ChunkData;
import com.easypolicy.chat.noguess.NoGuessData.FileData;
import com.easypolicy.chat.noguess.NoGuessData.PostData;
import com.easypolicy.chat.noguess.NoGuessData.Question;
import com.easypolicy.chat.noguess.NoGuessData.QuestionSetName;
import com.easypolicy.chat.noguess.Results.ChoiceRef;
import com.easypolicy.chat.noguess.Results.CitationRef;
import com.easypolicy.chat.noguess.Results.ModelCall;
import com.easypolicy.chat.noguess.Results.Reply;
import com.easypolicy.chat.service.AnswerService;
import com.easypolicy.chat.service.ChatProperties;
import com.easypolicy.chat.service.RetrievalService;
import com.easypolicy.indexing.service.IndexingWorker;
import com.easypolicy.post.domain.StoredFile;
import com.easypolicy.post.service.PostFileService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchConnectionDetails;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * "문서에 없으면 답하지 않는다"를 실제 모델로 잰다. 환경 변수 {@code NO_GUESS_SET}({@code tuning}|{@code final})과
 * {@code NO_GUESS_RUN}(실행 이름)이 있을 때만 실행한다. Ollama 주소는 {@code local} 프로파일의
 * {@code OLLAMA_EMBEDDING_URL}, {@code OLLAMA_LLM_URL}이다. PostgreSQL과 ES는 Testcontainers만 쓴다.
 *
 * <pre>
 * NO_GUESS_SET=tuning NO_GUESS_RUN=t1 ./gradlew test --tests '*NoGuessLiveTest' --rerun
 * </pre>
 *
 * <p>같은 실행 이름으로 다시 실행하면 끝난 호출을 건너뛰고 이어간다. {@code NO_GUESS_RETRIEVAL_ONLY=true}면 모델을
 * 부르지 않고 발행과 검색만 해 본다(조정용 묶음만). 결과는 {@code build/no-guess/<실행 이름>}에만 쓰고 로그와 표준
 * 출력에는 쓰지 않는다.
 */
@EnabledIfEnvironmentVariable(named = "NO_GUESS_SET", matches = "tuning|final")
@EnabledIfEnvironmentVariable(named = "NO_GUESS_RUN", matches = "[A-Za-z0-9._-]+")
@ActiveProfiles("local") // 모델, num_ctx, 예산, 하한은 로컬 실행의 실제 값을 쓴다
@Import({ElasticsearchTestConfiguration.class, NoGuessLiveTest.RecordingConfig.class})
class NoGuessLiveTest extends ApiTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class RecordingConfig {
        @Bean
        static BeanPostProcessor recordingChatPort() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) {
                    return bean instanceof ChatPort port ? new RecordingChatPort(port) : bean;
                }
            };
        }
    }

    private static final String SET_NAME = System.getenv("NO_GUESS_SET");
    private static final String RUN_NAME = System.getenv("NO_GUESS_RUN");

    @Autowired
    AnswerService answerService;

    @Autowired
    RetrievalService retrievalService;

    @Autowired
    ChatPort chatPort;

    @Autowired
    IndexingWorker indexingWorker;

    @Autowired
    PostFileService postFileService;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ChatModelProperties chatModelProperties;

    @Autowired
    ChatProperties chatProperties;

    @Autowired
    EmbeddingProperties embeddingProperties;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcConnectionDetails databaseConnection;

    @Autowired
    ElasticsearchContainer elasticsearch;

    @Autowired
    ElasticsearchConnectionDetails searchConnection;

    /** 청크 key별 색인된 글과 청크 id. */
    private final Map<String, ChatQueryRequest.Selected> idByKey = new HashMap<>();
    private final Map<String, String> keyById = new HashMap<>();

    /** 문항 파일이 없으면 컨테이너와 발행을 시작하기 전에 실패한다. */
    @BeforeAll
    static void requireQuestions() {
        NoGuessData.bytes(QuestionSetName.valueOf(SET_NAME.toUpperCase(Locale.ROOT)).file);
    }

    @Test
    @DisabledIfEnvironmentVariable(named = "NO_GUESS_RETRIEVAL_ONLY", matches = "true")
    void 지어낸_규정에_없는_것은_답하지_않는다() throws Exception {
        requireContainers();
        QuestionSetName set = QuestionSetName.valueOf(SET_NAME.toUpperCase(Locale.ROOT));
        Path directory = Path.of("build/no-guess", RUN_NAME);
        // 조건이 다르면 발행과 모델 호출 전에 끝낸다
        ResultStore store = ResultStore.open(directory, manifest(set));
        seed();

        List<Question> questions = NoGuessData.questions(set);
        new NoGuessRunner(store, answerer()).run(set, questions);

        Summary summary = new Summary(set, questions, store);
        Files.writeString(directory.resolve("summary.md"), summary.markdown(), StandardCharsets.UTF_8);
        assertThat(summary.missing()).as("끝나지 않은 호출. 같은 이름으로 다시 실행한다").isEmpty();
        if (set == QuestionSetName.FINAL) {
            assertThat(summary.violations()).as("최종 통과 기준. %s", directory).isEmpty();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "NO_GUESS_RETRIEVAL_ONLY", matches = "true")
    void 조정용_문항의_발행과_검색만_확인한다() throws Exception {
        requireContainers();
        assertThat(SET_NAME).as("최종 문항은 검색도 돌리지 않는다").isEqualTo("tuning");
        seed();

        List<String> lines = new ArrayList<>();
        for (Question question : NoGuessData.questions(QuestionSetName.TUNING)) {
            long startedAt = System.nanoTime();
            RetrievedContext context = retrievalService.retrieve(question.question());
            List<String> found = context.chunks().stream().map(ContextChunk::chunk)
                    .map(chunk -> keyById.get(chunk.documentId()))
                    .toList();
            assertThat(found).as(question.id()).isNotEmpty()
                    .doesNotContain("old-lodging", "old-daily", "old-claim", "w-remote-next", "w-overtime-old");
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("id", question.id());
            line.put("topVectorScore", context.topVectorScore());
            line.put("chunks", found);
            line.put("missingExpected", missing(question, found));
            line.put("elapsedMillis", (System.nanoTime() - startedAt) / 1_000_000);
            lines.add(NoGuessData.MAPPER.writeValueAsString(line));
        }
        Path directory = Path.of("build/no-guess", RUN_NAME);
        Files.createDirectories(directory);
        Files.write(directory.resolve("retrieval.jsonl"), lines, StandardCharsets.UTF_8);
    }

    private static List<String> missing(Question question, List<String> found) {
        List<String> expected = new ArrayList<>(question.expectedChunks());
        expected.addAll(question.candidates());
        expected.removeAll(found);
        return expected;
    }

    /** 로컬 Compose가 아니라 이 테스트의 컨테이너에 연결됐는지 확인한다. */
    private void requireContainers() {
        assertThat(databaseConnection.getJdbcUrl()).contains(":" + postgres.getMappedPort(5432) + "/");
        assertThat(searchConnection.getNodes()).singleElement()
                .satisfies(node -> assertThat(node.port()).isEqualTo(elasticsearch.getMappedPort(9200)));
    }

    private Map<String, String> manifest(QuestionSetName set) throws IOException, InterruptedException {
        Map<String, String> manifest = new LinkedHashMap<>();
        Process git = new ProcessBuilder("git", "rev-parse", "HEAD").start();
        String commit = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        assertThat(git.waitFor()).isZero();
        manifest.put("commit", commit);
        manifest.put("set", set.name());
        manifest.put("regulations", ResultStore.sha256(NoGuessData.bytes(NoGuessData.REGULATIONS)));
        manifest.put("questions", ResultStore.sha256(NoGuessData.bytes(set.file)));
        manifest.put("source", ResultStore.treeHash(Path.of("src/main"))); // 프롬프트와 설정 파일을 포함한다
        manifest.put("chatModel", "%s numCtx=%d numPredict=%d timeout=%s".formatted(chatModelProperties.model(),
                chatModelProperties.numCtx(), chatModelProperties.numPredict(), chatModelProperties.timeout()));
        manifest.put("chat", "contextTokens=%d minVectorScore=%s".formatted(chatProperties.contextTokens(),
                chatProperties.minVectorScore()));
        manifest.put("embeddingModel", embeddingProperties.model() + "@" + embeddingProperties.digest());
        return manifest;
    }

    private NoGuessRunner.Answerer answerer() {
        RecordingChatPort recorder = (RecordingChatPort) chatPort;
        return new NoGuessRunner.Answerer() {
            @Override
            public Reply answer(String question, String selectedChunk, boolean sourceOnly) {
                // 요청 DTO에 sourceOnly가 생기면 Selected에 넘긴다. 그 전에는 확인이 나오지 않아 true가 오지 않는다
                if (sourceOnly) {
                    throw new UnsupportedOperationException("sourceOnly 요청은 아직 연결하지 않았다");
                }
                recorder.drain();
                ChatQueryRequest request = new ChatQueryRequest(question,
                        selectedChunk == null ? null : idByKey.get(selectedChunk));
                ChatAnswerResponse response = answerService.answer(UUID.randomUUID().toString(), request, stage -> {
                });
                return new Reply(response.status().name(), response.answer(),
                        response.citations().stream()
                                .map(c -> new CitationRef(key(c.postId(), c.chunkId()), c.quotes()))
                                .toList(),
                        response.choices().stream()
                                // 응답 DTO에 sourceOnly가 생기면 c.sourceOnly()를 담는다
                                .map(c -> new ChoiceRef(key(c.postId(), c.chunkId()), c.label(), false))
                                .toList(),
                        recorder.drain());
            }

            @Override
            public List<ModelCall> failedModelCalls() {
                return recorder.drain();
            }
        };
    }

    private String key(Long postId, Long chunkId) {
        String id = postId + ":" + chunkId;
        return keyById.getOrDefault(id, "?" + id);
    }

    /** 게시판마다 글을 순서대로 만들어 실제 발행 과정으로 색인한다. */
    private void seed() throws Exception {
        for (BoardData board : NoGuessData.regulations().boards()) {
            long boardId = readNumber(postJson(json(Map.of("name", board.name())), "/api/boards"), "$.data.id");
            for (PostData data : board.posts()) {
                publishPost(boardId, data);
            }
        }
    }

    private void publishPost(long boardId, PostData data) throws Exception {
        long postId = readNumber(postJson(json(Map.of("title", data.title())), "/api/boards/{id}/posts", boardId),
                "$.data.id");
        Map<String, Long> fileIds = registerFiles(postId, data.files());
        String nodes = data.chunks().stream().map(chunk -> node(chunk, fileIds)).collect(Collectors.joining(","));
        String relations = data.relations().stream()
                .map(r -> json(Map.of("sourceKey", r.source(), "targetKey", r.target(), "relationType", r.type())))
                .collect(Collectors.joining(","));
        saveChunks(postId, nodes, relations).andExpect(status().isOk());
        approve(postId).andExpect(status().isOk());

        long jobId = readNumber(mvc.perform(post("/api/posts/{id}/publish", postId)
                .header("Idempotency-Key", UUID.randomUUID().toString())).andExpect(status().isAccepted()),
                "$.data.jobId");
        indexingWorker.runPending();
        assertThat(jdbc.queryForObject("select state from indexing_jobs where job_id = ?", String.class, jobId))
                .as("색인 작업 %s", data.key()).isEqualTo("SUCCESS");

        for (ChunkData chunk : data.chunks()) {
            // 제목이 같은 청크가 있어 본문까지 맞춰 찾는다
            Long chunkId = jdbc.queryForObject(
                    "select chunk_id from post_chunks where post_id = ? and title = ? and content = ?", Long.class,
                    postId, chunk.title(), chunk.content());
            idByKey.put(chunk.key(), new ChatQueryRequest.Selected(postId, chunkId, false));
            keyById.put(postId + ":" + chunkId, chunk.key());
        }
    }

    /** 검색은 원본 파일을 읽지 않으므로 파일 기록만 만든다. */
    private Map<String, Long> registerFiles(long postId, List<FileData> files) {
        List<Long> ids = postFileService.register(postId, files.stream()
                .map(file -> new StoredFile("no-guess-" + UUID.randomUUID(), file.name(), "application/pdf",
                        ResultStore.sha256(file.key().getBytes(StandardCharsets.UTF_8))))
                .toList());
        Map<String, Long> idByFile = new HashMap<>();
        for (int i = 0; i < files.size(); i++) {
            jdbc.update("update post_files set page_count = ? where file_id = ?", files.get(i).pages(), ids.get(i));
            idByFile.put(files.get(i).key(), ids.get(i));
        }
        return idByFile;
    }

    private static String node(ChunkData chunk, Map<String, Long> fileIds) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("key", chunk.key());
        node.put("parentKey", chunk.parent());
        node.put("type", chunk.type());
        node.put("title", chunk.title());
        node.put("content", chunk.content());
        node.put("clauseNo", chunk.clauseNo());
        node.put("effectiveFrom", chunk.effectiveFrom() == null ? null : chunk.effectiveFrom().toString());
        node.put("effectiveTo", chunk.effectiveTo() == null ? null : chunk.effectiveTo().toString());
        node.put("sources", chunk.file() == null ? List.of() : List.of(Map.of(
                "fileId", fileIds.get(chunk.file()), "pageStart", chunk.page(), "pageEnd", chunk.page())));
        return json(node);
    }

    private static String json(Object value) {
        return NoGuessData.MAPPER.writeValueAsString(value);
    }
}
