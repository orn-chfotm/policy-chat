package com.easypolicy.chat.service;

import java.time.Duration;
import org.springframework.stereotype.Component;

/** SSE 연결에 주석({@code : ping})을 보내는 주기. 쓰기에 실패하면 끊긴 연결로 본다. */
@Component
public class ChatPinger {

    /** API 계약의 고정값 */
    public static final Duration INTERVAL = Duration.ofSeconds(3);

    public ChatPinger() {
        this(INTERVAL);
    }

    /** 테스트에서 짧은 주기를 줄 때 쓴다. */
    public ChatPinger(Duration interval) {
    }
}
