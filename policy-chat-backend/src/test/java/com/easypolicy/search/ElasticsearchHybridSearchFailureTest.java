package com.easypolicy.search;

import static com.easypolicy.search.SearchFixtures.chunk;
import static com.easypolicy.search.SearchFixtures.vector;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.easypolicy.search.adapter.ElasticsearchSearchAdapter;
import com.easypolicy.search.port.HybridHits;
import com.easypolicy.search.port.SearchException;
import com.easypolicy.search.port.SearchException.Reason;
import com.easypolicy.search.port.SearchPort;
import com.easypolicy.search.port.SearchScope;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchClientAutoConfiguration;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchRestClientAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/** 가짜 HTTP 서버로 검색 실패를 만들어 빈 결과가 아니라 예외가 되는지, 질문과 본문이 새지 않는지 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class ElasticsearchHybridSearchFailureTest {

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackageClasses = ElasticsearchSearchAdapter.class)
    static class AdapterPackage {
    }

    private static final String QUESTION = "비밀질문";
    private static final String SECRET = "비밀본문";
    private static final SearchScope SCOPE = new SearchScope(List.of(1L), LocalDate.of(2026, 6, 15));

    private static final String SHARDS_OK = "\"_shards\":{\"total\":1,\"successful\":1,\"skipped\":0,\"failed\":0}";
    private static final String SHARDS_FAILED =
            "\"_shards\":{\"total\":2,\"successful\":1,\"skipped\":0,\"failed\":1}";
    private static final String HITS = "\"hits\":{\"total\":{\"value\":0,\"relation\":\"eq\"},\"hits\":[]}";

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private HttpServer server;
    private volatile Handler handler;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(exchange.getRequestURI() + "\n" + body);
            handler.handle(exchange);
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void 연결이_끊기면_UNAVAILABLE이다(CapturedOutput output) {
        handler = HttpExchange::close;

        assertFailure(this::searchHybrid, Reason.UNAVAILABLE, output);
        assertFailure(this::findRelated, Reason.UNAVAILABLE, output);
    }

    @Test
    void ES의_5xx는_UNAVAILABLE이고_reason을_옮기지_않는다(CapturedOutput output) {
        handler = exchange -> respond(exchange, 503, "{\"error\":{\"type\":\"unavailable\",\"reason\":\""
                + QUESTION + SECRET + "\"},\"status\":503}");

        assertFailure(this::searchHybrid, Reason.UNAVAILABLE, output);
        assertFailure(this::findRelated, Reason.UNAVAILABLE, output);
    }

    @Test
    void msearch의_두_번째_검색만_거절돼도_REJECTED다(CapturedOutput output) {
        handler = exchange -> respond(exchange, 200, msearch(success(SHARDS_OK), failure(400)));

        assertFailure(this::searchHybrid, Reason.REJECTED, output);
    }

    @Test
    void msearch의_첫_번째_검색만_일시_오류여도_UNAVAILABLE이다(CapturedOutput output) {
        handler = exchange -> respond(exchange, 200, msearch(failure(503), success(SHARDS_OK)));

        assertFailure(this::searchHybrid, Reason.UNAVAILABLE, output);
    }

    @Test
    void 일부_shard가_실패한_검색은_UNAVAILABLE이다(CapturedOutput output) {
        handler = exchange -> respond(exchange, 200, msearch(success(SHARDS_OK), success(SHARDS_FAILED)));
        assertFailure(this::searchHybrid, Reason.UNAVAILABLE, output);

        handler = exchange -> respond(exchange, 200, "{\"took\":1,\"timed_out\":false," + SHARDS_FAILED + ","
                + HITS + "}");
        assertFailure(this::findRelated, Reason.UNAVAILABLE, output);
    }

    @Test
    void 검색은_msearch_한_번이고_부분_결과를_허용하지_않는다() {
        handler = exchange -> respond(exchange, 200, msearch(success(SHARDS_OK), success(SHARDS_OK)));

        run(port -> {
            HybridHits hits = port.searchHybrid(SCOPE, QUESTION, List.of("제7조"), vector(1));
            assertThat(hits.lexical()).isEmpty();
            assertThat(hits.dense()).isEmpty();
        });

        assertThat(requests).singleElement().satisfies(request -> assertThat(request)
                .contains("_msearch", "allow_partial_search_results", "\"num_candidates\":100", "\"k\":20"));
    }

    @Test
    void 연결할_수_없으면_예외이고_글이나_핵심_청크가_없으면_부르지_않는다(CapturedOutput output) {
        server.stop(0);
        SearchScope empty = new SearchScope(List.of(), SCOPE.date());

        run(port -> {
            assertThat(port.searchHybrid(empty, QUESTION, List.of(), vector(1)))
                    .isEqualTo(new HybridHits(List.of(), List.of()));
            assertThat(port.findRelated(empty, List.of(chunk(1, 1).build()))).isEmpty();
            assertThat(port.findRelated(SCOPE, List.of())).isEmpty();
        });
        assertFailure(this::searchHybrid, Reason.UNAVAILABLE, output);
        assertFailure(this::findRelated, Reason.UNAVAILABLE, output);
    }

    @Test
    void 청크_조회의_장애는_SearchException이다(CapturedOutput output) {
        handler = HttpExchange::close;
        assertFailure(this::findChunk, Reason.UNAVAILABLE, output);

        handler = exchange -> respond(exchange, 503, "{\"error\":{\"type\":\"unavailable\",\"reason\":\""
                + QUESTION + SECRET + "\"},\"status\":503}");
        assertFailure(this::findChunk, Reason.UNAVAILABLE, output);

        handler = exchange -> respond(exchange, 400, failure(400));
        assertFailure(this::findChunk, Reason.REJECTED, output);

        handler = exchange -> respond(exchange, 200, "{\"took\":1,\"timed_out\":false," + SHARDS_FAILED + ","
                + HITS + "}");
        assertFailure(this::findChunk, Reason.UNAVAILABLE, output);
    }

    @Test
    void 청크_조회는_get이_아니라_검색_한_번이고_글이_없으면_부르지_않는다() {
        handler = exchange -> respond(exchange, 200, "{\"took\":1,\"timed_out\":false," + SHARDS_OK + ","
                + HITS + "}");

        run(port -> {
            assertThat(port.findChunk(new SearchScope(List.of(), SCOPE.date()), 1L, 1L)).isEmpty();
            assertThat(port.findChunk(SCOPE, 1L, 1L)).isEmpty();
        });

        assertThat(requests).singleElement().satisfies(request -> assertThat(request)
                .contains("_search", "allow_partial_search_results=false", "effectiveFrom", "effectiveTo",
                        "embedding")
                .doesNotContain("/_doc/"));
    }

    private void findChunk(SearchPort port) {
        port.findChunk(SCOPE, 1L, 1L);
    }

    private void searchHybrid(SearchPort port) {
        port.searchHybrid(SCOPE, QUESTION, List.of(), vector(1));
    }

    private void findRelated(SearchPort port) {
        port.findRelated(SCOPE, List.of(chunk(1, 1).content(SECRET).relations(2).build()));
    }

    /** 예외의 종류, cause까지의 message, 로그를 확인한다. 실패한 호출은 다시 보내지 않는다. */
    private void assertFailure(Consumer<SearchPort> call, Reason reason, CapturedOutput output) {
        requests.clear();
        run(port -> {
            Throwable thrown = catchThrowable(() -> call.accept(port));

            assertThat(thrown).isInstanceOfSatisfying(SearchException.class,
                    e -> assertThat(e.getReason()).isEqualTo(reason));
            for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
                assertThat(String.valueOf(cause.getMessage())).doesNotContain(QUESTION, SECRET);
            }
        });
        assertThat(requests).hasSizeLessThanOrEqualTo(1);
        assertThat(output.getAll()).doesNotContain(QUESTION, SECRET);
    }

    private void run(Consumer<SearchPort> call) {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class,
                        ElasticsearchRestClientAutoConfiguration.class, ElasticsearchClientAutoConfiguration.class))
                .withUserConfiguration(AdapterPackage.class)
                .withPropertyValues("spring.elasticsearch.uris=http://localhost:" + server.getAddress().getPort(),
                        "spring.elasticsearch.socket-timeout=1s")
                .run(context -> call.accept(context.getBean(SearchPort.class)));
    }

    private static String success(String shards) {
        return "{\"took\":1,\"timed_out\":false," + shards + "," + HITS + ",\"status\":200}";
    }

    private static String failure(int status) {
        return "{\"error\":{\"type\":\"search_phase_execution_exception\",\"reason\":\"" + QUESTION + SECRET
                + "\"},\"status\":" + status + "}";
    }

    private static String msearch(String lexical, String dense) {
        return "{\"took\":1,\"responses\":[" + lexical + "," + dense + "]}";
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("X-Elastic-Product", "Elasticsearch");
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @FunctionalInterface
    private interface Handler {
        void handle(HttpExchange exchange) throws IOException;
    }
}
