package com.easypolicy.ai.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.ai.port.EmbeddingException.Reason;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 가짜 Ollama 서버로 요청 값, 오류 구별, 응답 검증을 확인한다. */
class OllamaEmbeddingAdapterTest {

    private static final String DIGEST = "7907646426070047a77226ac3e684fbbe8410524f7b4a74d02837e43f2146bab";
    private static final String PROFILE = "bge-m3@sha256:" + DIGEST + "/1024/v1";
    /** 예외와 로그에 새면 안 되는 문자열 */
    private static final String SECRET = "비밀규정본문";

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final CountDownLatch release = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private HttpServer server;

    private volatile int status = 200;
    private volatile String body = "{}";
    /** true면 응답 머리만 보내고 본문을 붙잡는다. */
    private volatile boolean holdBody;
    private volatile boolean holdResponse;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + "\n" + request);
            if (holdResponse) {
                await();
            }
            byte[] response = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(status, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                if (holdBody) {
                    out.write(response, 0, 1);
                    out.flush();
                    await();
                    out.write(response, 1, response.length - 1);
                } else {
                    out.write(response);
                }
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        release.countDown();
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void sendsContractValuesAndReturnsVectorsInOrder() {
        body = embeddings(vector(1024, 1), vector(1024, 2));

        List<float[]> vectors = adapter().embed(List.of("첫째 입력", "둘째 입력"));

        assertThat(vectors).hasSize(2);
        assertThat(vectors.get(0)).hasSize(1024).containsOnly(1f);
        assertThat(vectors.get(1)).hasSize(1024).containsOnly(2f);
        assertThat(requests).hasSize(1);
        assertThat(requests.getFirst()).startsWith("POST /api/embed\n");
        String json = requests.getFirst().substring(requests.getFirst().indexOf('\n') + 1);
        assertThat(JsonPath.<String>read(json, "$.model")).isEqualTo("bge-m3");
        assertThat(JsonPath.<List<String>>read(json, "$.input")).containsExactly("첫째 입력", "둘째 입력");
        assertThat(JsonPath.<Boolean>read(json, "$.truncate")).isFalse();
        assertThat(JsonPath.<Integer>read(json, "$.options.num_ctx")).isEqualTo(8192);
        assertThat(JsonPath.<Integer>read(json, "$.options.num_batch")).isEqualTo(8192);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "413 | request too large | INPUT_TOO_LONG",
            "400 | the input length exceeds the context length | INPUT_TOO_LONG",
            "400 | invalid input type | INVALID",
            "404 | model not found | INVALID",
            "429 | too many requests | UNAVAILABLE",
            "500 | internal error | UNAVAILABLE",
            "503 | server busy | UNAVAILABLE"
    })
    void classifiesHttpErrorsWithoutRetryingOrLeakingBody(int code, String error, Reason reason) {
        status = code;
        body = "{\"error\":\"%s %s\"}".formatted(error, SECRET);

        assertFailure(catchThrowable(() -> adapter().embed(List.of(SECRET))), reason);
        assertThat(requests).hasSize(1);
    }

    @Test
    void connectionFailureIsUnavailable() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        var adapter = adapter("http://127.0.0.1:" + port, "bge-m3", DIGEST, Duration.ofSeconds(5));

        assertFailure(catchThrowable(() -> adapter.embed(List.of("입력"))), Reason.UNAVAILABLE);
        assertFailure(catchThrowable(adapter::fetchModelProfile), Reason.UNAVAILABLE);
    }

    @Test
    void slowResponseIsTimeout() {
        holdResponse = true;
        body = embeddings(vector(1024, 1));

        assertFailure(catchThrowable(() -> shortTimeoutAdapter().embed(List.of("입력"))), Reason.TIMEOUT);
        assertThat(requests).hasSize(1);
    }

    @Test
    void stalledResponseBodyIsTimeout() {
        holdBody = true;
        body = embeddings(vector(1024, 1));

        assertFailure(catchThrowable(() -> shortTimeoutAdapter().embed(List.of("입력"))), Reason.TIMEOUT);
    }

    @ParameterizedTest
    @ValueSource(ints = {1023, 1025})
    void wrongDimensionIsInvalid(int dimension) {
        body = embeddings(vector(1024, 1), vector(dimension, 1));

        assertFailure(catchThrowable(() -> adapter().embed(List.of("하나", "둘"))), Reason.INVALID);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void differentCountIsInvalid(int count) {
        body = embeddings(IntStream.range(0, count).mapToObj(i -> vector(1024, 1)).toArray(String[]::new));

        assertFailure(catchThrowable(() -> adapter().embed(List.of("하나", "둘"))), Reason.INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"embeddings\":[null]}", "{\"embeddings\":\"" + SECRET + "\"}", "not json"})
    void unreadableResponseIsInvalid(String response) {
        body = response;

        assertFailure(catchThrowable(() -> adapter().embed(List.of("입력"))), Reason.INVALID);
    }

    @ParameterizedTest
    @ValueSource(strings = {DIGEST, "sha256:" + DIGEST})
    void modelProfileUsesConfigurationWithoutCall(String digest) {
        var adapter = adapter(url(), "bge-m3", digest, Duration.ofSeconds(5));

        assertThat(adapter.modelProfile()).isEqualTo(PROFILE);
        assertThat(requests).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {DIGEST, "sha256:" + DIGEST})
    void fetchedProfileMatchesLatestTag(String digest) {
        body = tags("qwen3.5:4b", "other", "bge-m3:latest", digest);

        assertThat(adapter().fetchModelProfile()).isEqualTo(PROFILE);
        assertThat(requests).containsExactly("GET /api/tags\n");
    }

    @Test
    void fetchedProfileShowsDifferentDigest() {
        body = tags("bge-m3:latest", "abc123");

        assertThat(adapter().fetchModelProfile()).isEqualTo("bge-m3@sha256:abc123/1024/v1");
    }

    @Test
    void missingModelIsInvalid() {
        body = tags("bge-m3:567m", DIGEST, "bge-m3-other:latest", DIGEST);

        assertFailure(catchThrowable(() -> adapter().fetchModelProfile()), Reason.INVALID);
    }

    @Test
    void tagsServerErrorIsUnavailable() {
        status = 500;

        assertFailure(catchThrowable(() -> adapter().fetchModelProfile()), Reason.UNAVAILABLE);
        assertThat(requests).hasSize(1);
    }

    private static void assertFailure(Throwable thrown, Reason reason) {
        assertThat(thrown).isInstanceOf(EmbeddingException.class);
        assertThat(((EmbeddingException) thrown).getReason()).isEqualTo(reason);
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            assertThat(String.valueOf(cause.getMessage())).doesNotContain(SECRET);
        }
    }

    private OllamaEmbeddingAdapter adapter() {
        return adapter(url(), "bge-m3", DIGEST, Duration.ofSeconds(5));
    }

    private OllamaEmbeddingAdapter shortTimeoutAdapter() {
        return adapter(url(), "bge-m3", DIGEST, Duration.ofMillis(500));
    }

    private static OllamaEmbeddingAdapter adapter(String url, String model, String digest, Duration timeout) {
        return new OllamaEmbeddingAdapter(new EmbeddingProperties(url, model, digest, timeout));
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void await() {
        try {
            release.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String vector(int dimension, int value) {
        return IntStream.range(0, dimension).mapToObj(i -> String.valueOf(value))
                .collect(Collectors.joining(",", "[", "]"));
    }

    private static String embeddings(String... vectors) {
        return "{\"model\":\"bge-m3\",\"embeddings\":[%s]}".formatted(String.join(",", vectors));
    }

    /** 이름, digest를 번갈아 받아 Ollama의 tags 응답 형식으로 만든다. */
    private static String tags(String... namesAndDigests) {
        return IntStream.range(0, namesAndDigests.length / 2)
                .mapToObj(i -> """
                        {"name":"%1$s","model":"%1$s","modified_at":"2026-12-22T10:00:00.123456+09:00",\
                        "size":1,"digest":"%2$s","details":{"format":"gguf","family":"bert","families":["bert"]}}"""
                        .formatted(namesAndDigests[i * 2], namesAndDigests[i * 2 + 1]))
                .collect(Collectors.joining(",", "{\"models\":[", "]}"));
    }
}
