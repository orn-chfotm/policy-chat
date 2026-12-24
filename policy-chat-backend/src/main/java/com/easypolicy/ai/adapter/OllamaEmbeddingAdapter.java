package com.easypolicy.ai.adapter;

import com.easypolicy.ai.port.EmbeddingException;
import com.easypolicy.ai.port.EmbeddingException.Reason;
import com.easypolicy.ai.port.EmbeddingPort;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Ollama {@code /api/embed} 어댑터. Spring AI의 {@code OllamaApi}를 직접 쓴다.
 * 이 계층에는 재시도가 없어 한 번만 부른다. 상태 처리기를 먼저 등록해 HTTP 상태를 잃지 않는다.
 */
public class OllamaEmbeddingAdapter implements EmbeddingPort {

    private static final int DIMENSION = 1024;
    /** 임베딩 입력 형식 번호. 입력 조립 방식을 바꾸면 올린다. */
    private static final int INPUT_FORMAT = 1;
    /** Ollama의 임베딩 num_batch 기본값(2,048)보다 긴 입력을 받으려면 둘 다 보내야 한다. */
    private static final Map<String, Object> OPTIONS = Map.of("num_ctx", 8192, "num_batch", 8192);
    private static final String TOO_LONG_MESSAGE = "input length exceeds the context length";
    private static final String DIGEST_PREFIX = "sha256:";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

    private final OllamaApi api;
    private final String model;
    private final String digest;
    private final Duration timeout;

    public OllamaEmbeddingAdapter(EmbeddingProperties properties) {
        this.model = properties.model();
        this.digest = properties.digest();
        this.timeout = properties.timeout();
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build());
        factory.setReadTimeout(timeout);
        this.api = OllamaApi.builder()
                .baseUrl(requireHttpUrl(properties.baseUrl()))
                // 먼저 등록한 상태 처리기가 Spring AI의 기본 처리기보다 앞선다
                .restClientBuilder(RestClient.builder()
                        .requestFactory(factory)
                        .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> fail(response)))
                .build();
    }

    @Override
    public String modelProfile() {
        return profile(digest);
    }

    @Override
    public String fetchModelProfile() {
        var response = call(api::listModels);
        if (response == null || response.models() == null) {
            throw new EmbeddingException(Reason.INVALID, "Ollama 모델 목록 응답이 비어 있습니다.");
        }
        return response.models().stream()
                .filter(installed -> withTag(model).equals(installed.name()))
                .map(OllamaApi.Model::digest)
                .filter(found -> found != null && !found.isBlank())
                .findFirst()
                .map(this::profile)
                .orElseThrow(() -> new EmbeddingException(Reason.INVALID, "Ollama에 모델이 없습니다: " + model));
    }

    @Override
    public List<float[]> embed(List<String> inputs) {
        var request = new OllamaApi.EmbeddingsRequest(model, inputs, null, OPTIONS, false, null);
        var response = call(() -> api.embed(request));
        List<float[]> vectors = response == null ? null : response.embeddings();
        if (vectors == null || vectors.size() != inputs.size()) {
            throw new EmbeddingException(Reason.INVALID, "임베딩 응답의 벡터 개수가 입력 개수와 다릅니다.");
        }
        if (vectors.stream().anyMatch(vector -> vector == null || vector.length != DIMENSION)) {
            throw new EmbeddingException(Reason.INVALID, "임베딩 벡터가 " + DIMENSION + "차원이 아닙니다.");
        }
        return vectors;
    }

    private String profile(String value) {
        String hex = value.startsWith(DIGEST_PREFIX) ? value.substring(DIGEST_PREFIX.length()) : value;
        return "%s@%s%s/%d/v%d".formatted(model, DIGEST_PREFIX, hex, DIMENSION, INPUT_FORMAT);
    }

    /** 태그 없는 이름은 Ollama에서 {@code :latest}다. */
    private static String withTag(String name) {
        return name.contains(":") ? name : name + ":latest";
    }

    /** 운영에서 환경 변수가 빠지면 {@code ${...}} 문자열이 그대로 들어오므로 시작할 때 막는다. */
    private static String requireHttpUrl(String url) {
        if (url == null || !url.matches("https?://[^\\s${}]+")) {
            throw new IllegalStateException("easy-policy.ai.embedding.base-url에 Ollama 주소(http)를 설정해야 합니다.");
        }
        return url;
    }

    private <T> T call(Supplier<T> request) {
        long startedAt = System.nanoTime();
        try {
            return request.get();
        } catch (EmbeddingException e) {
            throw e;
        } catch (RuntimeException e) {
            throw translate(e, System.nanoTime() - startedAt >= timeout.toNanos());
        }
    }

    /**
     * 전송 오류를 구별한다. 본문을 받다가 제한 시간이 지나면 JDK 클라이언트는 스트림을 닫기만 해 일반 I/O 오류로
     * 보이므로 걸린 시간({@code expired})도 함께 본다. 응답을 해석하다 난 예외의 message에는 응답 본문이 섞일 수 있어
     * cause로 넘기지 않는다.
     */
    private static EmbeddingException translate(RuntimeException error, boolean expired) {
        Throwable transport = error;
        while (transport != null && !(transport instanceof IOException)) {
            transport = transport.getCause();
        }
        // 연결 제한 시간 초과는 HttpTimeoutException의 하위 타입이지만 연결 실패로 본다
        if (transport instanceof HttpConnectTimeoutException) {
            return new EmbeddingException(Reason.UNAVAILABLE, "Ollama에 연결할 수 없습니다.", transport);
        }
        if (expired || transport instanceof HttpTimeoutException) {
            return new EmbeddingException(Reason.TIMEOUT, "Ollama 응답 시간이 초과됐습니다.", transport);
        }
        if (transport != null) {
            return new EmbeddingException(Reason.UNAVAILABLE, "Ollama 호출에 실패했습니다.", transport);
        }
        return new EmbeddingException(Reason.INVALID,
                "Ollama 응답을 해석할 수 없습니다: " + error.getClass().getSimpleName());
    }

    /** 4xx·5xx를 상태 코드로 구별한다. 본문은 한도 초과 문구를 찾는 데만 쓴다. */
    private static void fail(ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        Reason reason;
        if (status == 413 || status == 400
                && new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8).contains(TOO_LONG_MESSAGE)) {
            reason = Reason.INPUT_TOO_LONG;
        } else {
            reason = status == 429 || status >= 500 ? Reason.UNAVAILABLE : Reason.INVALID;
        }
        throw new EmbeddingException(reason, "Ollama 호출이 실패했습니다. HTTP " + status);
    }
}
