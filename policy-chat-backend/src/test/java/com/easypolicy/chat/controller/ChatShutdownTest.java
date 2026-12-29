package com.easypolicy.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.easypolicy.ApiTest;
import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.chat.service.AnswerService;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.bean.override.BeanOverrideTestExecutionListener;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;

/** 애플리케이션을 끝내는 동안의 처리 중인 질문. 컨텍스트를 닫으므로 다른 테스트와 함께 쓰지 않는다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "easy-policy.storage.path=build/test-files",
        "easy-policy.chat.queue.capacity=2"
})
@DirtiesContext
// 본문이 닫은 컨텍스트를 테스트 리스너가 다시 시작하지 않게 필요한 리스너만 둔다
@TestExecutionListeners(mergeMode = TestExecutionListeners.MergeMode.REPLACE_DEFAULTS, listeners = {
        BeanOverrideTestExecutionListener.class,
        DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class})
class ChatShutdownTest extends ApiTest {

    private static final CountDownLatch STARTED = new CountDownLatch(1);
    private static final CountDownLatch RELEASE = new CountDownLatch(1);
    private static final CountDownLatch INTERRUPTED = new CountDownLatch(1);

    @LocalServerPort
    private int port;

    @Autowired
    private ConfigurableApplicationContext context;

    // Mockito bean은 닫은 컨텍스트에서 초기화할 수 없어 TestBean을 쓴다
    @TestBean
    private AnswerService answerService;

    static AnswerService answerService() {
        // AnswerService의 생성자 인자에 영향받지 않게 상속하지 않는다. requireSelectable은 아무것도 하지 않는다
        AnswerService mock = Mockito.mock(AnswerService.class);
        doAnswer(invocation -> {
            String requestId = invocation.getArgument(0);
            Consumer<ChatStage> progress = invocation.getArgument(2);
            progress.accept(ChatStage.GENERATING);
            STARTED.countDown();
            try {
                RELEASE.await(60, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                INTERRUPTED.countDown();
                Thread.currentThread().interrupt();
            }
            return ChatAnswerResponse.noEvidence(requestId);
        }).when(mock).answer(any(), any(), any());
        return mock;
    }

    @Test
    void interruptsRunningAnswerWithoutWaitingForGracefulShutdownTimeout() throws Exception {
        try (SseConnection stream = SseConnection.open(port, "{\"question\":\"종료 중 질문\"}")) {
            assertThat(STARTED.await(5, TimeUnit.SECONDS)).as("답변이 시작됨").isTrue();

            CompletableFuture<Void> closing = CompletableFuture.runAsync(context::close);

            // 웹 서버의 정상 종료 대기(30초)가 끝나기 전에 interrupt해야 한다
            assertThat(INTERRUPTED.await(10, TimeUnit.SECONDS)).isTrue();
            closing.get(20, TimeUnit.SECONDS);
        } finally {
            RELEASE.countDown();
        }
    }
}
