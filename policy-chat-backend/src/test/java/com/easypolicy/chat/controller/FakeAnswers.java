package com.easypolicy.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.easypolicy.chat.dto.ChatAnswerResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.chat.service.AnswerService;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** 가짜 답변. 질문마다 {@link Call} 하나를 두고 테스트가 열어 줄 때까지 붙잡는다. 답은 항상 근거 없음이다. */
final class FakeAnswers {

    private final Map<String, Call> calls = new ConcurrentHashMap<>();
    private final AtomicInteger running = new AtomicInteger();
    private volatile boolean releasedAll;

    static final class Call {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch interrupted = new CountDownLatch(1);
        volatile String requestId;
        volatile Consumer<ChatStage> progress;
        volatile RuntimeException failure;
        /** 답하기 전에 단계를 번갈아 알리는 횟수 */
        volatile int extraProgress;

        void assertStarted() throws InterruptedException {
            assertThat(started.await(5, TimeUnit.SECONDS)).as("답변이 시작됨").isTrue();
        }
    }

    void install(AnswerService answerService) {
        doAnswer(invocation -> answer(invocation.getArgument(0), invocation.getArgument(1),
                invocation.getArgument(2))).when(answerService).answer(any(), any(), any());
    }

    Call call(String question) {
        return calls.computeIfAbsent(question, key -> new Call());
    }

    /** 남은 답변을 모두 열고 끝날 때까지 기다린다. */
    void releaseAll() {
        releasedAll = true; // 이 뒤에 시작하는 대기 중 질문은 붙잡지 않는다
        calls.values().forEach(call -> call.release.countDown());
        await().atMost(Duration.ofSeconds(10)).until(() -> running.get() == 0);
    }

    private ChatAnswerResponse answer(String requestId, ChatQueryRequest request, Consumer<ChatStage> progress)
            throws InterruptedException {
        Call call = call(request.question());
        running.incrementAndGet();
        try {
            call.requestId = requestId;
            call.progress = progress;
            progress.accept(ChatStage.GENERATING);
            call.started.countDown();
            if (releasedAll) {
                call.release.countDown();
            }
            try {
                call.release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                call.interrupted.countDown();
                throw e;
            }
            if (call.failure != null) {
                throw call.failure;
            }
            for (int i = 0; i < call.extraProgress; i++) {
                progress.accept(i % 2 == 0 ? ChatStage.VERIFYING : ChatStage.GENERATING);
            }
            progress.accept(ChatStage.VERIFYING);
            return ChatAnswerResponse.noEvidence(requestId);
        } finally {
            running.decrementAndGet();
        }
    }
}
