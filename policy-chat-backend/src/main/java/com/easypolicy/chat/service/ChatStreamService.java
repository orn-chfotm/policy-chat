package com.easypolicy.chat.service;

import com.easypolicy.chat.code.ChatExceptionCode;
import com.easypolicy.chat.dto.ChatProgressResponse;
import com.easypolicy.chat.dto.ChatQueryRequest;
import com.easypolicy.chat.dto.ChatStage;
import com.easypolicy.global.error.code.ExceptionCode;
import com.easypolicy.global.error.code.SystemExceptionCode;
import com.easypolicy.global.error.exception.ApplicationException;
import com.easypolicy.global.error.exception.BaseException;
import com.easypolicy.global.response.FailResponse;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 질문 하나를 대기열에 넣고 진행 상황과 결과를 SSE로 보낸다. */
@Service
@RequiredArgsConstructor
public class ChatStreamService {

    private static final Logger log = LoggerFactory.getLogger(ChatStreamService.class);

    private final AnswerService answerService;
    private final ChatQueue chatQueue;
    private final ChatPinger chatPinger;
    private final ApplicationContext applicationContext;

    private final Set<ChatStream> streams = ConcurrentHashMap.newKeySet();
    private volatile boolean shuttingDown;

    /**
     * 고른 청크를 확인하고 질문을 대기열에 넣는다. 결과는 반환한 emitter로 {@code result}나 {@code error} 이벤트 한 번을
     * 보내고 닫는다. 연결이 끊기면 대기열에서 빼거나 처리 중인 스레드를 interrupt한다.
     *
     * @throws ApplicationException {@code CHAT_SELECTION_EXPIRED}, {@code CHAT_UNAVAILABLE}: 고른 청크 확인에 실패할 때.
     *                              {@code CHAT_BUSY}: 대기열이 찼을 때
     */
    public SseEmitter open(ChatQueryRequest request) {
        answerService.requireSelectable(request);
        String requestId = UUID.randomUUID().toString();
        ChatStream stream = new ChatStream();
        // 잠근 동안에는 작업 스레드가 보내지 못해 QUEUED가 항상 먼저 나간다
        synchronized (stream) {
            stream.ticket = chatQueue.submit(() -> answer(stream, requestId, request),
                    () -> fail(stream, requestId, new ApplicationException(ChatExceptionCode.CHAT_BUSY)));
            stream.start();
        }
        if (shuttingDown) {
            stream.complete();
        }
        return stream.emitter;
    }

    /** 종료로 끊기는 요청은 이벤트 없이 연결만 닫는다. 웹 서버의 정상 종료 대기보다 먼저 실행된다. */
    @EventListener
    public void shutdown(ContextClosedEvent event) {
        if (event.getApplicationContext() != applicationContext) {
            return;
        }
        shuttingDown = true;
        streams.forEach(ChatStream::complete);
        chatQueue.shutdown();
    }

    private void answer(ChatStream stream, String requestId, ChatQueryRequest request) {
        try {
            stream.finish("result", answerService.answer(requestId, request, stream::progress));
        } catch (Throwable e) { // 놓치면 결과 없이 ping만 계속 나간다
            fail(stream, requestId, e);
        }
    }

    /** 연결이 이미 닫혔으면 이벤트도 로그도 남기지 않는다. */
    private void fail(ChatStream stream, String requestId, Throwable e) {
        ExceptionCode code = e instanceof BaseException base
                ? base.getExceptionCode() : SystemExceptionCode.INTERNAL_ERROR;
        synchronized (stream) {
            if (stream.closed || shuttingDown) {
                return;
            }
            if (code.getStatus().is5xxServerError() && !code.isRoutineRejection()) {
                log.error("chat request {} failed: {}", requestId, code.getCode(), e);
            } else {
                log.warn("chat request {} rejected: {}", requestId, code.getCode());
            }
            stream.finish("error", new FailResponse(code.getCode(), code.getMessage(), List.of()));
        }
    }

    /** 요청 하나의 연결. 모든 전송과 종료는 이 객체의 잠금 안에서 한다. */
    private final class ChatStream {

        /** 자체 제한 시간을 두지 않는다. 끊김은 ping 쓰기 실패로 알아챈다. */
        private final SseEmitter emitter = new SseEmitter(0L);
        private ChatQueue.Ticket ticket;
        private Future<?> ping;
        private boolean closed;

        /** 잠금을 쥐고 {@link #ticket}을 지정한 뒤 부른다. */
        private void start() {
            streams.add(this);
            emitter.onError(e -> abandon());
            emitter.onTimeout(this::abandon);
            emitter.onCompletion(this::abandon);
            ping = chatPinger.start(() -> send(SseEmitter.event().comment(" ping")));
            if (ticket.queued()) {
                progress(ChatStage.QUEUED);
            }
        }

        private void progress(ChatStage stage) {
            send(SseEmitter.event().name("progress")
                    .data(new ChatProgressResponse(stage), MediaType.APPLICATION_JSON));
        }

        /** 마지막 이벤트를 보내고 연결을 닫는다. */
        private synchronized void finish(String name, Object data) {
            send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
            complete();
        }

        private void send(SseEmitter.SseEventBuilder event) {
            synchronized (this) {
                if (closed || shuttingDown) {
                    return;
                }
                try {
                    emitter.send(event);
                    return;
                } catch (Exception e) {
                    // 쓰기 실패는 끊긴 연결이다. 연결 정리는 서블릿 컨테이너가 한다
                    close();
                }
            }
            ticket.cancel();
        }

        /** 연결이 끊겼다. 남은 작업을 취소한다. */
        private void abandon() {
            synchronized (this) {
                if (closed) {
                    return;
                }
                close();
            }
            ticket.cancel();
        }

        private synchronized void complete() {
            if (closed) {
                return;
            }
            close();
            emitter.complete();
        }

        private void close() {
            closed = true;
            ping.cancel(false);
            streams.remove(this);
        }
    }
}
