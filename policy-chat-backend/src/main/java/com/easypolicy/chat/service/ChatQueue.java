package com.easypolicy.chat.service;

import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.global.error.exception.ApplicationException;
import java.time.Duration;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/**
 * 질문의 대기열. 동시에 {@code concurrency}개까지 처리하고 넘치면 들어온 순서대로 {@code queue.capacity}개까지
 * 기다린다.
 */
@Component
public class ChatQueue {

    private final int concurrency;
    private final int limit;
    private final Duration waitTimeout;
    private final ThreadPoolExecutor executor;
    private final ScheduledThreadPoolExecutor timer;

    private final Object lock = new Object();
    /** 처리 중이거나 기다리는 작업 수. {@link #lock}으로 지킨다. */
    private int registered;
    private boolean closed;

    public ChatQueue(ChatProperties properties) {
        this.concurrency = properties.concurrency();
        this.limit = concurrency + properties.queue().capacity();
        this.waitTimeout = properties.queue().waitTimeout();
        this.executor = new ThreadPoolExecutor(concurrency, concurrency, 0, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(), Thread.ofPlatform().name("chat-answer-", 1).factory());
        this.timer = new ScheduledThreadPoolExecutor(1,
                Thread.ofPlatform().name("chat-wait-timeout").daemon().factory());
        timer.setRemoveOnCancelPolicy(true);
    }

    /**
     * 작업을 등록한다. 작업은 대기열의 스레드에서 실행한다.
     *
     * @param work 자리 하나를 끝날 때까지 차지하는 작업
     * @param expired 차례를 기다린 시간이 {@code queue.waitTimeout}을 넘으면 {@code work} 대신 부른다
     * @throws ApplicationException {@code CHAT_BUSY}: 대기열이 찼거나 종료 중일 때
     */
    public Ticket submit(Runnable work, Runnable expired) {
        synchronized (lock) {
            if (closed || registered >= limit) {
                throw new ApplicationException(ChatExceptionCode.CHAT_BUSY);
            }
            Task task = new Task(work, expired, registered >= concurrency);
            registered++;
            // 작업이 먼저 시작해도 타이머를 지정한 뒤에 진행하도록 잠근다
            synchronized (task) {
                executor.execute(task);
                if (task.queued) {
                    task.timeout = timer.schedule(task::expire, waitTimeout.toNanos(), TimeUnit.NANOSECONDS);
                }
            }
            return task;
        }
    }

    /** 처리 중인 작업을 interrupt하고 스레드를 정리한다. 기다리던 작업은 시작하지 않는다. */
    public void shutdown() {
        synchronized (lock) {
            closed = true;
        }
        timer.shutdownNow();
        executor.shutdownNow();
    }

    private void release() {
        synchronized (lock) {
            registered--;
        }
    }

    /** 등록한 작업 하나. */
    public interface Ticket {

        /** 등록할 때 차례를 기다려야 했는지. */
        boolean queued();

        /** 대기 중이면 대기열에서 빼 자리를 바로 반환하고, 처리 중이면 그 스레드를 interrupt한다. */
        void cancel();
    }

    /**
     * 자리는 정확히 한 번 반환한다. 대기열에서 빼는 데 성공한 쪽(취소, 만료)이 반환하고, 그렇지 않으면 실행한 스레드가
     * 끝날 때 반환한다.
     */
    private final class Task implements Runnable, Ticket {

        private final Runnable work;
        private final Runnable expired;
        private final boolean queued;
        private ScheduledFuture<?> timeout;
        private Thread runner;
        private boolean cancelled;

        private Task(Runnable work, Runnable expired, boolean queued) {
            this.work = work;
            this.expired = expired;
            this.queued = queued;
        }

        @Override
        public void run() {
            boolean skip;
            synchronized (this) {
                stopTimer();
                skip = cancelled;
                if (!skip) {
                    runner = Thread.currentThread();
                }
            }
            try {
                if (!skip) {
                    work.run();
                }
            } finally {
                synchronized (this) {
                    runner = null; // 끝난 뒤의 취소가 다음 작업을 interrupt하지 않게 한다
                }
                release();
            }
        }

        @Override
        public boolean queued() {
            return queued;
        }

        @Override
        public void cancel() {
            if (executor.remove(this)) {
                synchronized (this) {
                    stopTimer();
                }
                release();
                return;
            }
            synchronized (this) {
                cancelled = true;
                if (runner != null) {
                    runner.interrupt();
                }
            }
        }

        private void expire() {
            if (executor.remove(this)) {
                release();
                expired.run();
            }
        }

        private void stopTimer() {
            if (timeout != null) {
                timeout.cancel(false);
            }
        }
    }
}
