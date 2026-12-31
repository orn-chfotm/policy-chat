package com.easypolicy.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import com.easypolicy.ApiTest;
import com.easypolicy.chat.service.AnswerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 대기 제한 시간. 동시 처리 1, 대기열 1, 대기 제한 300ms. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "easy-policy.storage.path=build/test-files",
        "easy-policy.chat.queue.capacity=1",
        "easy-policy.chat.queue.wait-timeout=300ms"
})
class ChatWaitTimeoutApiTest extends ApiTest {

    @LocalServerPort
    private int port;

    @MockitoBean
    private AnswerService answerService;

    private final FakeAnswers answers = new FakeAnswers();
    private CapturedLogs logs;

    @BeforeEach
    void setUp() {
        answers.install(answerService);
        logs = new CapturedLogs();
    }

    @AfterEach
    void tearDown() {
        try {
            answers.releaseAll();
        } finally {
            logs.close();
        }
    }

    @Test
    void sendsChatBusyAfterWaitTimeoutWithoutLimitingTheRunningOne() throws Exception {
        try (SseConnection first = ask("처리 중 질문")) {
            answers.call("처리 중 질문").assertStarted();
            try (SseConnection late = ask("오래 기다린 질문")) {
                assertThat(late.next().data()).isEqualTo("{\"stage\":\"QUEUED\"}");

                assertThat(late.rest()).containsExactly(new SseConnection.Event("error", """
                        {"code":"CHAT_BUSY","message":"질문이 많아 지금은 답할 수 없습니다. 잠시 후 다시 시도해주세요.",\
                        "details":[]}"""));
            }
            assertThat(logs.containing("CHAT_BUSY")).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getThrowableProxy()).isNull();
            });
            assertThat(logs.text()).doesNotContain("오래 기다린 질문");

            // 만료된 요청의 자리가 비어 다음 요청이 대기열에 들어간다. 처리 중인 요청은 300ms가 지나도 끝까지 간다
            try (SseConnection next = ask("그다음 질문")) {
                assertThat(next.status()).isEqualTo(200);
                assertThat(next.next().data()).isEqualTo("{\"stage\":\"QUEUED\"}");
            }
            answers.call("처리 중 질문").release.countDown();
            assertThat(first.rest()).extracting(SseConnection.Event::name).endsWith("result");
            assertThat(answers.call("오래 기다린 질문").started.getCount()).isEqualTo(1);
        }
    }

    private SseConnection ask(String question) {
        return SseConnection.open(port, "{\"question\":\"%s\"}".formatted(question));
    }
}
