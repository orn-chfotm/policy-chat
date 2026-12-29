package com.easypolicy.ai.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatModelException;
import com.easypolicy.ai.port.ChatPrompt;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 실제 Ollama를 부른다. {@code OLLAMA_TEST_URL}을 지정할 때만 실행한다. CPU에서는 호출 하나에 몇 분이 걸릴 수 있다.
 * Ollama 버전이나 모델을 바꾸면 schema 출력, 생각 끄기, 입력 초과 동작을 이 테스트로 다시 확인한다.
 */
@EnabledIfEnvironmentVariable(named = "OLLAMA_TEST_URL", matches = ".+")
class OllamaChatLiveTest {

    /** 생각 출력은 어댑터가 버리므로 원래 응답은 중계 서버에서 본다. */
    @Test
    void answersInSchemaWithoutThinking() throws IOException {
        var raw = new AtomicReference<String>();
        HttpServer proxy = recordingProxy(System.getenv("OLLAMA_TEST_URL"), raw);
        try {
            ChatCompletion completion = adapter("http://127.0.0.1:" + proxy.getAddress().getPort(), 400)
                    .generate(new ChatPrompt("제공된 근거만 사용한다. 근거 문장은 원문 그대로 쓰고 JSON으로만 답한다.",
                            "[근거 S1] 직원은 연차휴가를 사용하려면 사용 3일 전까지 신청해야 한다.\n"
                                    + "[질문] 연차휴가는 며칠 전에 신청하나요?", schema()));

            String thinking = JsonPath.parse(raw.get()).read("$.message.keys()").toString().contains("thinking")
                    ? JsonPath.read(raw.get(), "$.message.thinking") : null;
            System.out.printf("[live] content=%s%n[live] complete=%s promptTokens=%s outputTokens=%s thinking=%s%n",
                    completion.content(), completion.complete(), completion.promptTokens(),
                    completion.outputTokens(), thinking);
            assertThat(thinking).isNullOrEmpty();
            assertThat(completion.complete()).isTrue();
            assertThat(completion.promptTokens()).isPositive();
            assertThat(JsonPath.<String>read(completion.content(), "$.result"))
                    .isIn("ANSWERED", "NO_EVIDENCE", "CONFLICT", "NEEDS_CLARIFICATION");
            assertThat(JsonPath.<List<Object>>read(completion.content(), "$.evidence")).isNotNull();
            assertThat(JsonPath.<List<Object>>read(completion.content(), "$.candidates")).isNotNull();
            assertThat(JsonPath.<String>read(completion.content(), "$.answer")).isNotNull();
            assertThat(completion.content())
                    .containsSubsequence("\"result\"", "\"evidence\"", "\"candidates\"", "\"answer\"");
        } finally {
            proxy.stop(0);
        }
    }

    /** 문서는 num_ctx를 넘는 입력을 Ollama가 400으로 거부한다고 적었다. 잘라내면 이 테스트가 실패한다. */
    @Test
    void inputOverContextLengthIsRejected() {
        var completion = new AtomicReference<ChatCompletion>();
        String input = "직원은 연차휴가를 사용하려면 사전에 부서장의 승인을 받아야 한다. ".repeat(600);

        Throwable thrown = catchThrowable(() -> completion.set(adapter(System.getenv("OLLAMA_TEST_URL"), 1)
                .generate(new ChatPrompt("근거만 사용한다.", input, schema()))));

        System.out.printf("[live] inputChars=%d thrown=%s completion=%s%n", input.length(), thrown, completion.get());
        assertThat(thrown).isInstanceOfSatisfying(ChatModelException.class,
                error -> assertThat(error.getReason()).isEqualTo(ChatModelException.Reason.INVALID));
    }

    private static OllamaChatAdapter adapter(String url, int numPredict) {
        return new OllamaChatAdapter(
                new ChatModelProperties(url, "qwen3.5:4b", 4096, numPredict, Duration.ofMinutes(8)));
    }

    private static HttpServer recordingProxy(String target, AtomicReference<String> raw) throws IOException {
        HttpServer proxy = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        proxy.createContext("/", exchange -> {
            var request = HttpRequest.newBuilder(URI.create(target + exchange.getRequestURI().getPath()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(exchange.getRequestBody().readAllBytes()))
                    .build();
            try (HttpClient client = HttpClient.newHttpClient()) {
                var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                raw.set(new String(response.body(), StandardCharsets.UTF_8));
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
                exchange.sendResponseHeaders(response.statusCode(), response.body().length);
                exchange.getResponseBody().write(response.body());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        proxy.start();
        return proxy;
    }

    private static Map<String, Object> schema() {
        Map<String, Object> item = ordered("type", "object",
                "properties", ordered("sourceId", ordered("type", "string"), "quote", ordered("type", "string")),
                "required", List.of("sourceId", "quote"));
        Map<String, Object> properties = ordered(
                "result", ordered("type", "string",
                        "enum", List.of("ANSWERED", "NO_EVIDENCE", "CONFLICT", "NEEDS_CLARIFICATION")),
                "evidence", ordered("type", "array", "items", item),
                "candidates", ordered("type", "array", "items", ordered("type", "string")),
                "answer", ordered("type", "string"));
        return ordered("type", "object", "properties", properties,
                "required", List.of("result", "evidence", "candidates", "answer"));
    }

    private static Map<String, Object> ordered(Object... keysAndValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }
}
