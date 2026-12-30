package com.easypolicy.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.easypolicy.ApiTest;
import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.chat.service.AnswerService;
import com.easypolicy.chat.service.ChatPinger;
import com.easypolicy.global.error.exception.ApplicationException;
import com.jayway.jsonpath.JsonPath;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 실제 포트에서 확인하는 질문 응답의 스트림, 대기, 취소. 동시 처리 1, 대기열 1. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "easy-policy.storage.path=build/test-files",
        "easy-policy.chat.queue.capacity=1",
        // SseEmitter가 서버의 비동기 요청 제한 시간을 쓰면 처리 중에 끊긴다
        "spring.mvc.async.request-timeout=500ms"
})
class ChatStreamApiTest extends ApiTest {

    private static final String BUSY_BODY = """
            {"code":"CHAT_BUSY","message":"질문이 많아 지금은 답할 수 없습니다. 잠시 후 다시 시도해주세요.","details":[]}""";

    @LocalServerPort
    private int port;

    @MockitoBean
    private AnswerService answerService;

    @TestBean
    private ChatPinger chatPinger;

    private final FakeAnswers answers = new FakeAnswers();
    private final List<SseConnection> connections = new ArrayList<>();
    private CapturedLogs logs;

    static ChatPinger chatPinger() {
        return new ChatPinger(Duration.ofMillis(50));
    }

    @BeforeEach
    void setUp() {
        answers.install(answerService);
        logs = new CapturedLogs();
    }

    @AfterEach
    void tearDown() {
        try {
            answers.releaseAll();
            // 대기 중이던 질문까지 끝나야 다음 테스트의 질문이 바로 처리된다
            connections.forEach(ChatStreamApiTest::drain);
        } finally {
            connections.forEach(SseConnection::close);
            logs.close();
        }
    }

    @Test
    void streamsProgressAndUnwrappedResultThenCloses() {
        FakeAnswers.Call call = answers.call("바로 처리");
        call.release.countDown();

        SseConnection stream = ask("바로 처리");

        assertThat(stream.status()).isEqualTo(200);
        assertThat(stream.header("content-type")).startsWith("text/event-stream");
        assertThat(stream.header("cache-control")).isEqualTo("no-store");
        assertThat(stream.header("x-accel-buffering")).isEqualTo("no");
        List<SseConnection.Event> events = stream.rest();
        assertThat(events).extracting(SseConnection.Event::name).containsExactly("progress", "progress", "result");
        assertThat(events.get(0).data()).isEqualTo("{\"stage\":\"GENERATING\"}");
        assertThat(events.get(1).data()).isEqualTo("{\"stage\":\"VERIFYING\"}");
        String result = events.get(2).data();
        assertThat(JsonPath.<String>read(result, "$.status")).isEqualTo("NO_EVIDENCE");
        assertThat(JsonPath.<String>read(result, "$.requestId")).isEqualTo(call.requestId);
        assertThat(UUID.fromString(call.requestId)).hasToString(call.requestId);
    }

    @Test
    void sendsQueuedToWaitingRequestAndRunsItNext() throws Exception {
        SseConnection first = ask("첫 질문");
        answers.call("첫 질문").assertStarted();
        SseConnection second = ask("둘째 질문");

        assertThat(second.next()).isEqualTo(progress(ChatStage.QUEUED));
        answers.call("첫 질문").release.countDown();
        assertThat(first.rest()).extracting(SseConnection.Event::name).containsExactly("progress", "progress", "result");
        answers.call("둘째 질문").release.countDown();
        assertThat(second.next()).isEqualTo(progress(ChatStage.GENERATING));
        assertThat(second.next()).isEqualTo(progress(ChatStage.VERIFYING));
        assertThat(second.next().name()).isEqualTo("result");
        assertThat(second.next()).isNull();
        assertThat(answers.call("둘째 질문").requestId).isNotEqualTo(answers.call("첫 질문").requestId);
    }

    @Test
    void pingsWhileWaitingAndProcessingBeyondAsyncRequestTimeout() throws Exception {
        SseConnection first = ask("긴 질문");
        answers.call("긴 질문").assertStarted();
        SseConnection second = ask("기다리는 질문");

        // 50ms마다 20번이면 비동기 요청 제한 시간 500ms를 넘긴다
        first.awaitPings(20);
        second.awaitPings(20);

        answers.call("긴 질문").release.countDown();
        answers.call("기다리는 질문").release.countDown();
        assertThat(first.rest()).extracting(SseConnection.Event::name).endsWith("result");
        assertThat(second.rest()).extracting(SseConnection.Event::name).endsWith("result");
    }

    @Test
    void keepsEventsAndPingsWholeAndWritesNothingAfterResult() throws Exception {
        FakeAnswers.Call call = answers.call("많은 단계");
        call.extraProgress = 3000;
        SseConnection stream = ask("많은 단계");
        call.assertStarted();
        stream.awaitPings(1);

        call.release.countDown();

        List<String> lines = new ArrayList<>();
        for (String line = stream.line(); line != null; line = stream.line()) {
            lines.add(line);
        }
        assertThat(lines).allMatch(line -> line.isEmpty() || line.equals(": ping")
                || line.matches("event: ?(progress|result)")
                || line.matches("data: ?\\{.*}"));
        int result = lines.indexOf(lines.stream().filter(line -> line.matches("event: ?result")).findFirst()
                .orElseThrow());
        assertThat(lines.subList(result + 2, lines.size())).allMatch(String::isEmpty);
        assertThatCode(() -> call.progress.accept(ChatStage.VERIFYING)).doesNotThrowAnyException();
    }

    @Test
    void rejectsWithoutOpeningStreamWhenQueueIsFull() throws Exception {
        fillQueue();

        for (String accept : List.of(SseConnection.CONTRACT_ACCEPT, "text/event-stream")) {
            SseConnection rejected = open(body("넘친 질문"), "application/json", accept);

            assertThat(rejected.status()).isEqualTo(503);
            assertThat(rejected.header("content-type")).startsWith("application/json");
            assertThat(rejected.body()).isEqualTo(BUSY_BODY);
        }
        assertThat(answers.call("넘친 질문").started.getCount()).isEqualTo(1);
        assertThat(logs.containing("CHAT_BUSY")).hasSize(2).allSatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getThrowableProxy()).isNull();
        });
        assertThat(logs.text()).doesNotContain("넘친 질문");
    }

    @Test
    void checksSelectionBeforeQueueRegistration() throws Exception {
        fillQueue();
        doThrow(new ApplicationException(ChatExceptionCode.CHAT_SELECTION_EXPIRED))
                .when(answerService).requireSelectable(any());

        SseConnection rejected = open("""
                {"question":"고른 질문","selected":{"postId":3,"chunkId":25}}""");

        assertThat(rejected.status()).isEqualTo(409);
        assertThat(rejected.body()).contains("\"code\":\"CHAT_SELECTION_EXPIRED\"");
        verify(answerService).requireSelectable(
                new ChatQueryRequest("고른 질문", new ChatQueryRequest.Selected(3L, 25L, false)));

        open("""
                {"question":"확인 질문","selected":{"postId":3,"chunkId":25,"sourceOnly":true}}""");

        verify(answerService).requireSelectable(
                new ChatQueryRequest("확인 질문", new ChatQueryRequest.Selected(3L, 25L, true)));
    }

    @ParameterizedTest
    @ValueSource(strings = {SseConnection.CONTRACT_ACCEPT, "text/event-stream"})
    void respondsInvalidInputAsJsonBeforeStream(String accept) {
        for (String body : List.of(
                "{}",
                "{\"question\":\"   \"}",
                body("가".repeat(501)),
                "{\"question\":\"질문\",\"selected\":{\"postId\":3}}",
                "{\"question\":\"질문\",\"selected\":{\"chunkId\":25}}",
                "{\"question\":\"질문\",\"selected\":{\"postId\":0,\"chunkId\":25}}",
                "{\"question\":")) {
            SseConnection rejected = open(body, "application/json", accept);

            assertThat(rejected.status()).as(body).isEqualTo(400);
            assertThat(rejected.header("content-type")).as(body).startsWith("application/json");
            assertThat(rejected.body()).as(body).contains("\"code\":\"INVALID_INPUT\"");
        }
        verify(answerService, never()).requireSelectable(any());
        verify(answerService, never()).answer(any(), any(), any());
    }

    @Test
    void namesInvalidFields() {
        assertThat(open("{\"question\":\"질문\",\"selected\":{\"postId\":3}}").body())
                .contains("\"field\":\"selected.chunkId\"");
    }

    @Test
    void acceptsQuestionOfFiveHundredCharactersAfterStripping() {
        String question = "가".repeat(500);
        answers.call(question).release.countDown();

        SseConnection stream = ask("  " + question + "  ");

        assertThat(stream.status()).isEqualTo(200);
        assertThat(stream.rest()).extracting(SseConnection.Event::name).endsWith("result");
    }

    @ParameterizedTest
    @ValueSource(strings = {SseConnection.CONTRACT_ACCEPT, "text/event-stream"})
    void rejectsNonJsonContentType(String accept) {
        SseConnection rejected = open(body("질문"), "text/plain", accept);

        assertThat(rejected.status()).isEqualTo(415);
        assertThat(rejected.header("content-type")).startsWith("application/json");
        assertThat(rejected.body()).contains("\"code\":\"UNSUPPORTED_MEDIA_TYPE\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {SseConnection.CONTRACT_ACCEPT, "text/event-stream"})
    void respondsSelectionCheckFailureAsJsonBeforeStream(String accept) {
        doThrow(new ApplicationException(ChatExceptionCode.CHAT_UNAVAILABLE))
                .when(answerService).requireSelectable(any());

        SseConnection rejected = open(body("질문"), "application/json", accept);

        assertThat(rejected.status()).isEqualTo(503);
        assertThat(rejected.header("content-type")).startsWith("application/json");
        assertThat(rejected.body()).contains("\"code\":\"CHAT_UNAVAILABLE\"");
    }

    @ParameterizedTest
    @EnumSource(names = {"CHAT_TIMEOUT", "CHAT_UNAVAILABLE", "CHAT_SELECTION_EXPIRED"})
    void sendsFailureAsErrorEventAndLogsByStatus(ChatExceptionCode code) {
        String question = "실패하는 질문 " + code;
        FakeAnswers.Call call = answers.call(question);
        call.failure = new ApplicationException(code);
        call.release.countDown();

        SseConnection stream = ask(question);

        assertThat(stream.rest()).containsExactly(progress(ChatStage.GENERATING), new SseConnection.Event("error",
                "{\"code\":\"%s\",\"message\":\"%s\",\"details\":[]}".formatted(code.getCode(), code.getMessage())));
        List<ILoggingEvent> events = logs.containing(code.getCode());
        assertThat(events).singleElement().satisfies(event -> {
            boolean serverError = code.getStatus().is5xxServerError();
            assertThat(event.getLevel()).isEqualTo(serverError ? Level.ERROR : Level.WARN);
            assertThat(event.getThrowableProxy() != null).isEqualTo(serverError);
            assertThat(event.getFormattedMessage()).contains(call.requestId);
        });
        assertThat(logs.text()).doesNotContain(question);
    }

    @Test
    void sendsInternalErrorForUnexpectedExceptionAndFreesThePlace() {
        FakeAnswers.Call call = answers.call("터지는 질문");
        call.failure = new IllegalStateException("내부 사정");
        call.release.countDown();

        List<SseConnection.Event> events = ask("터지는 질문").rest();

        assertThat(events).extracting(SseConnection.Event::name).containsExactly("progress", "error");
        assertThat(JsonPath.<String>read(events.get(1).data(), "$.code")).isEqualTo("INTERNAL_ERROR");
        assertThat(events.get(1).data()).doesNotContain("내부 사정");
        assertThat(logs.containing("INTERNAL_ERROR")).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getThrowableProxy()).isNotNull();
            assertThat(event.getFormattedMessage()).contains(call.requestId);
        });
        assertThat(logs.text()).doesNotContain("터지는 질문");
        answers.call("다음 질문").release.countDown();
        // 앞 작업이 자리를 돌려주기 직전이면 QUEUED가 먼저 올 수 있다
        assertThat(ask("다음 질문").rest()).contains(progress(ChatStage.GENERATING))
                .extracting(SseConnection.Event::name).endsWith("result");
    }

    @Test
    void interruptsAnswerWhenClientDisconnectsAndStartsTheNext() throws Exception {
        SseConnection first = ask("끊을 질문");
        answers.call("끊을 질문").assertStarted();
        SseConnection second = ask("다음 질문");
        assertThat(second.next()).isEqualTo(progress(ChatStage.QUEUED));

        first.close();

        assertThat(answers.call("끊을 질문").interrupted.await(5, TimeUnit.SECONDS)).isTrue();
        answers.call("다음 질문").release.countDown();
        assertThat(second.rest()).extracting(SseConnection.Event::name).containsExactly("progress", "progress", "result");
        assertThat(logs.problems()).isEmpty();
    }

    @Test
    void removesDisconnectedWaitingRequestAndFreesItsPlace() throws Exception {
        SseConnection first = ask("처리 중 질문");
        answers.call("처리 중 질문").assertStarted();
        SseConnection leaving = ask("떠나는 질문");
        assertThat(leaving.next()).isEqualTo(progress(ChatStage.QUEUED));

        leaving.close();

        // 끊긴 것을 알아채기 전에는 대기열이 차 있어 503이다
        SseConnection[] next = new SseConnection[1];
        await().atMost(Duration.ofSeconds(5)).until(() -> {
            next[0] = ask("새 질문");
            return next[0].status() == 200;
        });
        assertThat(next[0].next()).isEqualTo(progress(ChatStage.QUEUED));
        answers.call("새 질문").release.countDown();
        answers.call("처리 중 질문").release.countDown();
        assertThat(first.rest()).extracting(SseConnection.Event::name).endsWith("result");
        assertThat(next[0].rest()).extracting(SseConnection.Event::name).endsWith("result");
        assertThat(answers.call("떠나는 질문").started.getCount()).isEqualTo(1);
        assertThat(logs.problems()).allMatch(message -> message.contains("CHAT_BUSY"));
    }

    private static void drain(SseConnection connection) {
        try {
            connection.rest();
        } catch (UncheckedIOException e) {
            // 테스트가 끊은 연결은 읽을 수 없다
        }
    }

    /** 처리 하나와 대기 하나로 채운다. */
    private void fillQueue() throws InterruptedException {
        ask("자리를 차지한 질문");
        answers.call("자리를 차지한 질문").assertStarted();
        assertThat(ask("대기 중인 질문").next()).isEqualTo(progress(ChatStage.QUEUED));
    }

    private static SseConnection.Event progress(ChatStage stage) {
        return new SseConnection.Event("progress", "{\"stage\":\"%s\"}".formatted(stage));
    }

    private static String body(String question) {
        return "{\"question\":\"%s\"}".formatted(question);
    }

    private SseConnection ask(String question) {
        return open(body(question));
    }

    private SseConnection open(String body) {
        return open(body, "application/json", SseConnection.CONTRACT_ACCEPT);
    }

    private SseConnection open(String body, String contentType, String accept) {
        SseConnection connection = SseConnection.open(port, body, contentType, accept);
        connections.add(connection);
        return connection;
    }
}
