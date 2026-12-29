package com.easypolicy.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.global.error.exception.ApplicationException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ChatQueueTest {

    private static final Duration LONG = Duration.ofMinutes(1);

    private final List<CountDownLatch> releases = new ArrayList<>();
    private ChatQueue queue;

    @AfterEach
    void release() {
        releases.forEach(CountDownLatch::countDown);
        if (queue != null) {
            queue.shutdown();
        }
    }

    @Test
    void runsAtMostConcurrencyAndStartsNextWhenOneFinishes() throws Exception {
        queue = queue(2, 5, LONG);
        Held first = new Held();
        Held second = new Held();
        Held third = new Held();

        submit(first);
        submit(second);
        ChatQueue.Ticket waiting = submit(third);

        first.assertStarted();
        second.assertStarted();
        assertThat(waiting.queued()).isTrue();
        assertThat(third.started.getCount()).isEqualTo(1);
        first.release.countDown();
        third.assertStarted();
    }

    @Test
    void runsWaitingWorkInArrivalOrder() throws Exception {
        queue = queue(1, 5, LONG);
        Held first = new Held();
        List<Integer> order = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(4);
        submit(first);
        for (int i = 0; i < 4; i++) {
            int number = i;
            queue.submit(() -> {
                order.add(number);
                done.countDown();
            }, () -> {
            });
        }

        first.release.countDown();

        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(order).containsExactly(0, 1, 2, 3);
    }

    @Test
    void rejectsWithChatBusyWhenQueueIsFull() {
        queue = queue(1, 2, LONG);

        assertThat(submit(new Held()).queued()).isFalse();
        assertThat(submit(new Held()).queued()).isTrue();
        assertThat(submit(new Held()).queued()).isTrue();

        assertThatThrownBy(() -> submit(new Held()))
                .isInstanceOfSatisfying(ApplicationException.class,
                        e -> assertThat(e.getExceptionCode()).isEqualTo(ChatExceptionCode.CHAT_BUSY));
    }

    @Test
    void expiresWorkThatWaitedTooLongAndFreesItsPlace() throws Exception {
        queue = queue(1, 1, Duration.ofMillis(200));
        Held running = new Held();
        Held late = new Held();
        submit(running);
        submit(late);

        assertThat(late.expired.await(5, TimeUnit.SECONDS)).isTrue();

        Held next = new Held();
        submit(next);
        running.release.countDown();
        next.assertStarted();
        assertThat(late.started.getCount()).isEqualTo(1);
    }

    @Test
    void doesNotExpireWorkThatAlreadyStarted() throws Exception {
        queue = queue(1, 2, Duration.ofMillis(200));
        Held running = new Held();
        Held late = new Held();
        submit(running);
        submit(late);

        // 뒤에 등록한 작업이 만료됐으면 먼저 시작한 작업의 대기 제한 시간도 지났다
        assertThat(late.expired.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(running.expired.getCount()).isEqualTo(1);
        assertThat(running.interrupted.getCount()).isEqualTo(1);
        running.release.countDown();
        assertThat(running.finished.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void doesNotExpireWorkThatWaitedAndThenStarted() throws Exception {
        queue = queue(1, 2, Duration.ofMillis(500));
        Held first = new Held();
        Held second = new Held();
        submit(first);
        submit(second);
        first.release.countDown();
        second.assertStarted();

        Held late = new Held();
        submit(late);
        assertThat(late.expired.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(second.expired.getCount()).isEqualTo(1);
        assertThat(second.interrupted.getCount()).isEqualTo(1);
    }

    @Test
    void cancellingWaitingWorkFreesItsPlaceImmediately() throws Exception {
        queue = queue(1, 1, LONG);
        Held running = new Held();
        Held cancelled = new Held();
        Held next = new Held();
        submit(running);
        submit(cancelled).cancel();

        submit(next);
        running.release.countDown();

        next.assertStarted();
        assertThat(cancelled.started.getCount()).isEqualTo(1);
        assertThat(cancelled.expired.getCount()).isEqualTo(1);
        assertThat(running.interrupted.getCount()).isEqualTo(1);
    }

    @Test
    void doesNotExpireCancelledWork() throws Exception {
        queue = queue(1, 2, Duration.ofMillis(200));
        Held cancelled = new Held();
        Held late = new Held();
        submit(new Held());
        submit(cancelled).cancel();
        submit(late);

        assertThat(late.expired.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(cancelled.expired.getCount()).isEqualTo(1);
    }

    @Test
    void cancellingRunningWorkInterruptsItAndStartsNextWithoutInterruptStatus() throws Exception {
        queue = queue(1, 1, LONG);
        Held running = new Held();
        running.restoreInterrupt = true;
        Held next = new Held();
        ChatQueue.Ticket ticket = submit(running);
        running.assertStarted();
        submit(next);

        ticket.cancel();

        assertThat(running.interrupted.await(5, TimeUnit.SECONDS)).isTrue();
        next.assertStarted();
        assertThat(next.interruptedAtStart).isFalse();
        assertThat(next.interrupted.getCount()).isEqualTo(1);
    }

    @Test
    void cancellingFinishedWorkDoesNotInterruptTheNextOne() throws Exception {
        queue = queue(1, 1, LONG);
        Held done = new Held();
        Held next = new Held();
        ChatQueue.Ticket ticket = submit(done);
        done.release.countDown();
        assertThat(done.finished.await(5, TimeUnit.SECONDS)).isTrue();
        submit(next);
        next.assertStarted();

        ticket.cancel();
        next.release.countDown();

        assertThat(next.finished.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(next.interrupted.getCount()).isEqualTo(1);
    }

    @Test
    void freesThePlaceWhenWorkThrows() throws Exception {
        queue = queue(1, 1, LONG);
        CountDownLatch thrown = new CountDownLatch(2);
        queue.submit(() -> {
            thrown.countDown();
            throw new IllegalStateException("실패하는 작업");
        }, () -> {
        });
        queue.submit(() -> {
            thrown.countDown();
            throw new AssertionError("실패하는 작업");
        }, () -> {
        });
        assertThat(thrown.await(5, TimeUnit.SECONDS)).isTrue();

        Held next = new Held();
        submit(next);

        next.assertStarted();
    }

    @Test
    void shutdownInterruptsRunningWorkAndDoesNotStartWaitingWork() throws Exception {
        queue = queue(1, 1, LONG);
        Held running = new Held();
        Held waiting = new Held();
        submit(running);
        running.assertStarted();
        submit(waiting);

        queue.shutdown();

        assertThat(running.interrupted.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(running.finished.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(waiting.started.getCount()).isEqualTo(1);
    }

    private static ChatQueue queue(int concurrency, int capacity, Duration waitTimeout) {
        return new ChatQueue(new ChatProperties(1000, 0.5, concurrency,
                new ChatProperties.Queue(capacity, waitTimeout), List.of()));
    }

    private ChatQueue.Ticket submit(Held held) {
        releases.add(held.release);
        return queue.submit(held, held.expired::countDown);
    }

    /** 열어 줄 때까지 자리를 잡고 있는 작업. */
    private static final class Held implements Runnable {

        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final CountDownLatch interrupted = new CountDownLatch(1);
        private final CountDownLatch finished = new CountDownLatch(1);
        private final CountDownLatch expired = new CountDownLatch(1);
        private volatile boolean interruptedAtStart;
        private volatile boolean restoreInterrupt;

        @Override
        public void run() {
            interruptedAtStart = Thread.currentThread().isInterrupted();
            started.countDown();
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                interrupted.countDown();
                if (restoreInterrupt) {
                    Thread.currentThread().interrupt();
                }
            } finally {
                finished.countDown();
            }
        }

        private void assertStarted() throws InterruptedException {
            assertThat(started.await(5, TimeUnit.SECONDS)).as("작업이 시작됨").isTrue();
        }
    }
}
