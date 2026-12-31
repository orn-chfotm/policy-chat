package com.easypolicy.chat.service;

import java.time.Duration;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** SSE 연결에 주석({@code : ping})을 보내는 주기. 쓰기에 실패하면 끊긴 연결로 본다. */
@Component
public class ChatPinger {

    /** API 계약의 고정값 */
    public static final Duration INTERVAL = Duration.ofSeconds(3);

    private final Duration interval;
    private final ScheduledThreadPoolExecutor scheduler;

    public ChatPinger() {
        this(INTERVAL);
    }

    /** 테스트에서 짧은 주기를 줄 때 쓴다. */
    public ChatPinger(Duration interval) {
        this.interval = interval;
        this.scheduler = new ScheduledThreadPoolExecutor(1,
                Thread.ofPlatform().name("chat-ping").daemon().factory());
        scheduler.setRemoveOnCancelPolicy(true);
    }

    /**
     * {@code ping}을 주기마다 부른다. {@code ping}이 예외를 던지면 반복이 멈춘다.
     *
     * @return 취소하면 반복을 멈춘다
     */
    public Future<?> start(Runnable ping) {
        long nanos = interval.toNanos();
        return scheduler.scheduleWithFixedDelay(ping, nanos, nanos, TimeUnit.NANOSECONDS);
    }
}
