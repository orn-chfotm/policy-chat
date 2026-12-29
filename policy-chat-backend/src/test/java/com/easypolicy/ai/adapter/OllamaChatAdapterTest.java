package com.easypolicy.ai.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatModelException;
import com.easypolicy.ai.port.ChatModelException.Reason;
import com.easypolicy.ai.port.ChatPrompt;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 가짜 Ollama 서버로 요청 값, 오류 구별, 취소를 확인한다. */
@Timeout(60)
@ExtendWith(OutputCaptureExtension.class)
class OllamaChatAdapterTest {

    /** 예외와 로그에 새면 안 되는 문자열 */
    private static final String SECRET = "비밀규정본문";

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final CountDownLatch release = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private HttpServer server;

    private volatile int status = 200;
    private volatile String body = answer("stop");
    private volatile boolean holdResponse;
    private volatile boolean holdBody;
    /** 0보다 크면 본문을 이 간격으로 조금씩 보낸다. */
    private volatile long trickleMillis;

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
                } else if (trickleMillis > 0) {
                    for (byte value : response) {
                        out.write(value);
                        out.flush();
                        sleep(trickleMillis);
                    }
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
    void sendsContractValues() {
        adapter().generate(prompt("지침", "질문"));

        assertThat(requests).hasSize(1);
        assertThat(requests.getFirst()).startsWith("POST /api/chat\n");
        String json = requests.getFirst().substring(requests.getFirst().indexOf('\n') + 1);
        assertThat(JsonPath.<String>read(json, "$.model")).isEqualTo("qwen3.5:4b");
        assertThat(JsonPath.<Boolean>read(json, "$.think")).isFalse();
        assertThat(JsonPath.<Boolean>read(json, "$.stream")).isFalse();
        assertThat(JsonPath.<List<String>>read(json, "$.messages[*].role")).containsExactly("system", "user");
        assertThat(JsonPath.<List<String>>read(json, "$.messages[*].content")).containsExactly("지침", "질문");
        assertThat(JsonPath.<Integer>read(json, "$.options.num_ctx")).isEqualTo(4096);
        assertThat(JsonPath.<Integer>read(json, "$.options.num_predict")).isEqualTo(400);
        assertThat(JsonPath.<Number>read(json, "$.options.temperature").doubleValue()).isZero();
        assertThat(JsonPath.<String>read(json, "$.format.type")).isEqualTo("object");
    }

    /** 근거를 답보다 먼저 쓰게 하려면 요청 JSON에서 속성 순서가 그대로여야 한다. 이름순과 다른 순서로 확인한다. */
    @Test
    void keepsSchemaPropertyOrder() {
        adapter().generate(prompt("지침", "질문"));

        assertThat(requests).hasSize(1);
        String json = requests.getFirst();
        String format = json.substring(json.indexOf("\"format\""));
        assertThat(format).containsSubsequence("\"result\"", "\"evidence\"", "\"candidates\"", "\"answer\"");
        assertThat(format.indexOf("\"sourceId\"")).isLessThan(format.indexOf("\"quote\""));
    }

    @Test
    void returnsContentAndTokenCountsWithoutThinking() {
        ChatCompletion completion = adapter().generate(prompt("지침", "질문"));

        assertThat(completion).isEqualTo(new ChatCompletion("{\"answer\":\"답\"}", true, 120, 30));
    }

    @ParameterizedTest
    @ValueSource(strings = {"length", "load", ""})
    void onlyStopIsComplete(String doneReason) {
        body = answer(doneReason);

        ChatCompletion completion = adapter().generate(prompt("지침", "질문"));

        assertThat(completion.content()).isEqualTo("{\"answer\":\"답\"}");
        assertThat(completion.complete()).isFalse();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "400 | INVALID",
            "404 | INVALID",
            "413 | INVALID",
            "429 | UNAVAILABLE",
            "500 | UNAVAILABLE",
            "503 | UNAVAILABLE"
    })
    void classifiesHttpErrorsWithoutRetryingOrLeakingBody(int code, Reason reason, CapturedOutput output) {
        status = code;
        body = "{\"error\":\"%s\"}".formatted(SECRET);

        assertFailure(catchThrowable(() -> adapter().generate(prompt(SECRET, SECRET))), reason);
        assertThat(requests).hasSize(1);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"message\":null}", "{\"message\":{\"role\":\"assistant\"}}",
            "{\"message\":\"" + SECRET + "\"}", "{\"prompt_eval_count\":\"" + SECRET + "\"}", "not json " + SECRET
    })
    void unreadableResponseIsInvalid(String response, CapturedOutput output) {
        body = response;

        assertFailure(catchThrowable(() -> adapter().generate(prompt(SECRET, SECRET))), Reason.INVALID);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    void connectionFailureIsUnavailable() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        var adapter = adapter("http://127.0.0.1:" + port, Duration.ofSeconds(5));

        assertFailure(catchThrowable(() -> adapter.generate(prompt(SECRET, SECRET))), Reason.UNAVAILABLE);
    }

    @Test
    void slowResponseIsTimeout() {
        holdResponse = true;

        assertFailure(catchThrowable(() -> adapter(url(), Duration.ofMillis(500)).generate(prompt("지침", "질문"))),
                Reason.TIMEOUT);
        assertThat(requests).hasSize(1);
    }

    @Test
    void stalledResponseBodyIsTimeout() {
        holdBody = true;

        assertFailure(catchThrowable(() -> adapter(url(), Duration.ofMillis(500)).generate(prompt("지침", "질문"))),
                Reason.TIMEOUT);
    }

    /** 조각마다의 간격은 제한 시간보다 짧아도 전체가 길면 실패한다. */
    @Test
    void timeoutCoversTheWholeBody() {
        trickleMillis = 50;

        assertFailure(catchThrowable(() -> adapter(url(), Duration.ofMillis(500)).generate(prompt("지침", "질문"))),
                Reason.TIMEOUT);
    }

    @Test
    void interruptBeforeResponseHeadersClosesConnection(CapturedOutput output) throws Exception {
        assertCancel(null);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    void interruptWhileReadingBodyClosesConnection() throws Exception {
        assertCancel("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 1000\r\n\r\n{");
    }

    /**
     * 요청을 받고 {@code partial}만 보낸 채 붙잡는 서버를 띄우고, 호출 중인 스레드를 interrupt한다. 서버 소켓의 읽기가
     * 끝나면 클라이언트가 연결을 끊은 것이다.
     */
    private void assertCancel(String partial) throws Exception {
        var received = new CountDownLatch(1);
        var disconnected = new CompletableFuture<Void>();
        try (ServerSocket socket = new ServerSocket(0)) {
            executor.submit(() -> {
                try (Socket connection = socket.accept()) {
                    InputStream in = connection.getInputStream();
                    readRequest(in);
                    if (partial != null) {
                        connection.getOutputStream().write(partial.getBytes(StandardCharsets.UTF_8));
                        connection.getOutputStream().flush();
                    }
                    received.countDown();
                    try {
                        while (in.read() >= 0) {
                            // 끊길 때까지 기다린다
                        }
                    } catch (SocketException reset) {
                        // 재설정도 끊김이다
                    }
                    disconnected.complete(null);
                }
                return null;
            });
            var adapter = adapter("http://127.0.0.1:" + socket.getLocalPort(), Duration.ofSeconds(30));
            var thrown = new CompletableFuture<Throwable>();
            var interrupted = new CompletableFuture<Boolean>();
            Thread caller = new Thread(() -> {
                thrown.complete(catchThrowable(() -> adapter.generate(prompt(SECRET, SECRET))));
                interrupted.complete(Thread.currentThread().isInterrupted());
            });
            caller.start();

            assertThat(received.await(10, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(200); // 본문 일부를 받는 경우 읽기 단계에 들어가게 한다
            caller.interrupt();

            assertFailure(thrown.get(3, TimeUnit.SECONDS), Reason.CANCELLED);
            assertThat(interrupted.get(1, TimeUnit.SECONDS)).isTrue();
            disconnected.get(3, TimeUnit.SECONDS);
        }
    }

    /** 요청 머리와 {@code Content-Length}만큼의 본문을 읽는다. */
    private static void readRequest(InputStream in) throws IOException {
        StringBuilder head = new StringBuilder();
        while (!head.toString().endsWith("\r\n\r\n")) {
            head.append((char) in.read());
        }
        int length = head.toString().lines()
                .filter(line -> line.toLowerCase().startsWith("content-length:"))
                .mapToInt(line -> Integer.parseInt(line.substring(line.indexOf(':') + 1).strip()))
                .findFirst()
                .orElse(-1);
        if (length >= 0) {
            in.readNBytes(length);
            return;
        }
        // chunked: 마지막 조각까지 읽는다
        StringBuilder chunks = new StringBuilder();
        while (!chunks.toString().endsWith("0\r\n\r\n")) {
            chunks.append((char) in.read());
        }
    }

    private static void assertFailure(Throwable thrown, Reason reason) {
        assertThat(thrown).isInstanceOf(ChatModelException.class);
        assertThat(((ChatModelException) thrown).getReason()).isEqualTo(reason);
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            assertThat(String.valueOf(cause.getMessage())).doesNotContain(SECRET);
        }
    }

    private OllamaChatAdapter adapter() {
        return adapter(url(), Duration.ofSeconds(5));
    }

    private static OllamaChatAdapter adapter(String url, Duration timeout) {
        return new OllamaChatAdapter(new ChatModelProperties(url, "qwen3.5:4b", 4096, 400, timeout));
    }

    private static ChatPrompt prompt(String system, String user) {
        Map<String, Object> item = ordered("type", "object",
                "properties", ordered("sourceId", ordered("type", "string"), "quote", ordered("type", "string")));
        Map<String, Object> properties = ordered(
                "result", ordered("type", "string"),
                "evidence", ordered("type", "array", "items", item),
                "candidates", ordered("type", "array"),
                "answer", ordered("type", "string"));
        return new ChatPrompt(system, user, ordered("type", "object", "properties", properties));
    }

    private static Map<String, Object> ordered(Object... keysAndValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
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

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String answer(String doneReason) {
        return """
                {"model":"qwen3.5:4b","created_at":"2026-12-29T01:00:00.123456Z",\
                "message":{"role":"assistant","content":"{\\"answer\\":\\"답\\"}","thinking":"생각"},\
                "done":true,"done_reason":"%s","prompt_eval_count":120,"eval_count":30}""".formatted(doneReason);
    }
}
