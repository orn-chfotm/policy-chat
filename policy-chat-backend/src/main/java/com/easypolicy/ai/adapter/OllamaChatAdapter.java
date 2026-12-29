package com.easypolicy.ai.adapter;

import com.easypolicy.ai.port.ChatCompletion;
import com.easypolicy.ai.port.ChatModelException;
import com.easypolicy.ai.port.ChatModelException.Reason;
import com.easypolicy.ai.port.ChatPort;
import com.easypolicy.ai.port.ChatPrompt;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.ThinkOption;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Ollama {@code /api/chat} 어댑터. Spring AI의 {@code OllamaApi}를 직접 쓴다. 한 번만 부르고 재시도하지 않는다.
 *
 * <p>JDK {@link HttpClient}는 응답을 기다리거나 읽는 스레드가 interrupt되면 연결을 끊는다. Ollama는 연결이 끊기면
 * 생성을 멈춘다.
 */
public class OllamaChatAdapter implements ChatPort {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

    private final OllamaApi api;
    private final String model;
    private final Map<String, Object> options;
    private final Duration timeout;

    public OllamaChatAdapter(ChatModelProperties properties) {
        this.model = properties.model();
        this.options = Map.of("num_ctx", properties.numCtx(), "num_predict", properties.numPredict(),
                "temperature", 0);
        this.timeout = properties.timeout();
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build());
        // 응답 본문을 다 받을 때까지의 전체 시간이다
        factory.setReadTimeout(timeout);
        this.api = OllamaApi.builder()
                .baseUrl(properties.baseUrl())
                // 먼저 등록한 상태 처리기가 Spring AI의 기본 처리기보다 앞선다
                .restClientBuilder(RestClient.builder()
                        .requestFactory(factory)
                        .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> fail(response)))
                .build();
    }

    @Override
    public ChatCompletion generate(ChatPrompt prompt) {
        var request = OllamaApi.ChatRequest.builder(model)
                .messages(List.of(
                        message(OllamaApi.Message.Role.SYSTEM, prompt.system()),
                        message(OllamaApi.Message.Role.USER, prompt.user())))
                .stream(false)
                .think(ThinkOption.ThinkBoolean.DISABLED)
                .format(prompt.schema())
                .options(options)
                .build();
        var response = call(request);
        if (response == null || response.message() == null || response.message().content() == null) {
            throw new ChatModelException(Reason.INVALID, "Ollama 응답에 답이 없습니다.");
        }
        return new ChatCompletion(response.message().content(), "stop".equals(response.doneReason()),
                response.promptEvalCount(), response.evalCount());
    }

    private static OllamaApi.Message message(OllamaApi.Message.Role role, String content) {
        return OllamaApi.Message.builder(role).content(content).build();
    }

    private OllamaApi.ChatResponse call(OllamaApi.ChatRequest request) {
        long startedAt = System.nanoTime();
        try {
            return api.chat(request);
        } catch (ChatModelException e) {
            throw e;
        } catch (RuntimeException e) {
            if (interrupted(e)) {
                Thread.currentThread().interrupt();
                throw new ChatModelException(Reason.CANCELLED, "Ollama 호출이 취소됐습니다.");
            }
            throw translate(e, System.nanoTime() - startedAt >= timeout.toNanos());
        }
    }

    /** 전송 계층은 interrupt를 I/O 오류로 감싸며 interrupt 상태를 지울 수 있어 원인도 함께 본다. */
    private static boolean interrupted(Throwable error) {
        if (Thread.currentThread().isInterrupted()) {
            return true;
        }
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof InterruptedException) {
                return true;
            }
        }
        return false;
    }

    /**
     * 전송 오류를 구별한다. 본문을 받다가 제한 시간이 지나면 JDK 클라이언트는 스트림을 닫기만 해 일반 I/O 오류로
     * 보이므로 걸린 시간({@code expired})도 함께 본다. 응답을 해석하다 난 예외의 message에는 응답 본문이 섞일 수 있어
     * cause로 넘기지 않는다.
     */
    private static ChatModelException translate(RuntimeException error, boolean expired) {
        Throwable transport = error;
        while (transport != null && !(transport instanceof IOException)) {
            transport = transport.getCause();
        }
        // 연결 제한 시간 초과는 HttpTimeoutException의 하위 타입이지만 연결 실패로 본다
        if (transport instanceof HttpConnectTimeoutException) {
            return new ChatModelException(Reason.UNAVAILABLE, "Ollama에 연결할 수 없습니다.", transport);
        }
        if (expired || transport instanceof HttpTimeoutException) {
            return new ChatModelException(Reason.TIMEOUT, "Ollama 응답 시간이 초과됐습니다.", transport);
        }
        if (transport != null) {
            return new ChatModelException(Reason.UNAVAILABLE, "Ollama 호출에 실패했습니다.", transport);
        }
        return new ChatModelException(Reason.INVALID,
                "Ollama 응답을 해석할 수 없습니다: " + error.getClass().getSimpleName());
    }

    /** 4xx·5xx를 상태 코드로만 구별한다. 본문은 읽지 않는다. */
    private static void fail(ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        Reason reason = status == 429 || status >= 500 ? Reason.UNAVAILABLE : Reason.INVALID;
        throw new ChatModelException(reason, "Ollama 호출이 실패했습니다. HTTP " + status);
    }
}
