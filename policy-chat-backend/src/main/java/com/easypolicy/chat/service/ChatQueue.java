package com.easypolicy.chat.service;

import org.springframework.stereotype.Component;

/**
 * 질문의 대기열. 동시에 {@code concurrency}개까지 처리하고 넘치면 들어온 순서대로 {@code queue.capacity}개까지
 * 기다린다.
 */
@Component
public class ChatQueue {

    public ChatQueue(ChatProperties properties) {
    }

    /**
     * 작업을 등록한다. 작업은 대기열의 스레드에서 실행한다.
     *
     * @param work 자리 하나를 끝날 때까지 차지하는 작업
     * @param expired 차례를 기다린 시간이 {@code queue.waitTimeout}을 넘으면 {@code work} 대신 부른다
     * @throws com.easypolicy.global.error.exception.ApplicationException {@code CHAT_BUSY}: 대기열이 찼을 때
     */
    public Ticket submit(Runnable work, Runnable expired) {
        // 골격: 아직 아무것도 실행하지 않는다
        return new Ticket() {
            @Override
            public boolean queued() {
                return false;
            }

            @Override
            public void cancel() {
            }
        };
    }

    /** 처리 중인 작업을 interrupt하고 스레드를 정리한다. 기다리던 작업은 시작하지 않는다. */
    public void shutdown() {
    }

    /** 등록한 작업 하나. */
    public interface Ticket {

        /** 등록할 때 차례를 기다려야 했는지. */
        boolean queued();

        /** 대기 중이면 대기열에서 빼 자리를 바로 반환하고, 처리 중이면 그 스레드를 interrupt한다. */
        void cancel();
    }
}
