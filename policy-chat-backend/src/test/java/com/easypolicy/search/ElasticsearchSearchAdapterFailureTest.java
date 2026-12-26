package com.easypolicy.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.easypolicy.search.adapter.ElasticsearchSearchAdapter;
import com.easypolicy.search.port.SearchException;
import com.easypolicy.search.port.SearchException.Reason;
import com.easypolicy.search.port.SearchPort;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchClientAutoConfiguration;
import org.springframework.boot.elasticsearch.autoconfigure.ElasticsearchRestClientAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/** 가짜 HTTP 서버로 ES의 일시 오류와 해석할 수 없는 응답을 만들어 오류 분류와 요청 횟수를 확인한다. */
class ElasticsearchSearchAdapterFailureTest {

    // 운영처럼 adapter 패키지의 Bean을 모두 읽는다
    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackageClasses = ElasticsearchSearchAdapter.class)
    static class AdapterPackage {
    }

    private final AtomicInteger requests = new AtomicInteger();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private HttpServer server;
    private volatile Handler handler;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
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
    void 응답_시간이_초과되면_UNAVAILABLE이다() {
        handler = exchange -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        };

        // 서버가 연결을 닫기(5초) 전에 클라이언트의 제한 시간(1초)으로 끝나야 한다
        assertFailure(port -> {
            long started = System.nanoTime();
            try {
                port.refresh();
            } finally {
                assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4));
            }
        }, Reason.UNAVAILABLE);
    }

    @Test
    void 응답_없이_연결이_끊기면_UNAVAILABLE이고_다시_보내지_않는다() {
        handler = HttpExchange::close;

        // 존재 확인(HEAD)은 HTTP 클라이언트가 기본으로 다시 보낼 수 있는 요청이다
        assertFailure(port -> port.ensureIndex("profile"), Reason.UNAVAILABLE);
    }

    @Test
    void 응답_본문이_중간에_끊기면_UNAVAILABLE이다() {
        handler = exchange -> {
            headers(exchange);
            exchange.sendResponseHeaders(200, 1_000);
            exchange.getResponseBody().write("{\"_shards\":".getBytes(StandardCharsets.UTF_8));
            exchange.getResponseBody().flush();
            exchange.close();
        };

        assertFailure(SearchPort::refresh, Reason.UNAVAILABLE);
    }

    @Test
    void ES가_429로_거절하면_UNAVAILABLE이고_다시_보내지_않는다() {
        handler = exchange -> respond(exchange, 429,
                "{\"error\":{\"type\":\"es_rejected_execution_exception\",\"reason\":\"busy\"},\"status\":429}");

        assertFailure(SearchPort::refresh, Reason.UNAVAILABLE);
    }

    @Test
    void ES_형식이_아닌_503도_UNAVAILABLE이고_다시_보내지_않는다() {
        handler = exchange -> {
            byte[] body = "<html>unavailable</html>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html");
            exchange.sendResponseHeaders(503, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        };

        assertFailure(SearchPort::refresh, Reason.UNAVAILABLE);
    }

    @Test
    void 해석할_수_없는_정상_응답은_REJECTED다() {
        handler = exchange -> respond(exchange, 200, "not-json");

        assertFailure(SearchPort::refresh, Reason.REJECTED);
    }

    private void assertFailure(Consumer<SearchPort> call, Reason reason) {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class,
                        ElasticsearchRestClientAutoConfiguration.class, ElasticsearchClientAutoConfiguration.class))
                .withUserConfiguration(AdapterPackage.class)
                .withPropertyValues("spring.elasticsearch.uris=http://localhost:" + server.getAddress().getPort(),
                        "spring.elasticsearch.socket-timeout=1s")
                .run(context -> {
                    SearchPort port = context.getBean(SearchPort.class);

                    SearchException e = catchThrowableOfType(SearchException.class, () -> call.accept(port));

                    assertThat(e).isNotNull();
                    assertThat(e.getReason()).isEqualTo(reason);
                    assertThat(e.getCause()).isNull();
                    assertThat(requests).hasValue(1);
                });
    }

    private static void headers(HttpExchange exchange) {
        exchange.getResponseHeaders().set("X-Elastic-Product", "Elasticsearch");
        exchange.getResponseHeaders().set("Content-Type", "application/json");
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        headers(exchange);
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @FunctionalInterface
    private interface Handler {
        void handle(HttpExchange exchange) throws IOException;
    }
}
