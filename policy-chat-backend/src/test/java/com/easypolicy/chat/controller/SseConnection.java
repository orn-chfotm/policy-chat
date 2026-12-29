package com.easypolicy.chat.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 원시 소켓으로 보낸 질문 하나. 줄 단위로 읽어 이벤트 순서와 ping을 확인하고, 소켓을 닫아 클라이언트의 취소를 만든다.
 * 10초 동안 읽을 것이 없으면 실패한다.
 */
final class SseConnection implements AutoCloseable {

    static final String CONTRACT_ACCEPT = "text/event-stream, application/json";

    private final Socket socket;
    private final InputStream in;
    private final Map<String, String> headers = new LinkedHashMap<>();
    private final int status;
    private final boolean chunked;
    private int chunkRemaining;
    private boolean ended;

    record Event(String name, String data) {
    }

    static SseConnection open(int port, String body) {
        return open(port, body, "application/json", CONTRACT_ACCEPT);
    }

    static SseConnection open(int port, String body, String contentType, String accept) {
        try {
            return new SseConnection(port, body, contentType, accept);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private SseConnection(int port, String body, String contentType, String accept) throws IOException {
        socket = new Socket(InetAddress.getLoopbackAddress(), port);
        socket.setSoTimeout(10_000);
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        String head = "POST /api/chat/query HTTP/1.1\r\n"
                + "Host: localhost:" + port + "\r\n"
                + "Content-Type: " + contentType + "\r\n"
                + "Accept: " + accept + "\r\n"
                + "Content-Length: " + content.length + "\r\n"
                + "Connection: close\r\n\r\n";
        socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
        socket.getOutputStream().write(content);
        socket.getOutputStream().flush();
        in = socket.getInputStream();
        status = Integer.parseInt(rawLine().split(" ")[1]);
        for (String line = rawLine(); !line.isEmpty(); line = rawLine()) {
            int colon = line.indexOf(':');
            headers.put(line.substring(0, colon).toLowerCase(Locale.ROOT), line.substring(colon + 1).strip());
        }
        chunked = "chunked".equalsIgnoreCase(headers.get("transfer-encoding"));
    }

    int status() {
        return status;
    }

    /** 없으면 null. 이름은 소문자 */
    String header(String name) {
        return headers.get(name);
    }

    /** 본문의 다음 줄. 끝났으면 null */
    String line() {
        try {
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            for (int b = bodyByte(); b != -1; b = bodyByte()) {
                if (b == '\n') {
                    return line.toString(StandardCharsets.UTF_8).stripTrailing();
                }
                line.write(b);
            }
            return line.size() == 0 ? null : line.toString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 주석을 건너뛴 다음 이벤트. 본문이 끝났으면 null */
    Event next() {
        String name = null;
        String data = null;
        for (String line = line(); line != null; line = line()) {
            if (line.startsWith("event:")) {
                name = line.substring("event:".length()).strip();
            } else if (line.startsWith("data:")) {
                data = line.substring("data:".length()).strip();
            } else if (line.isEmpty() && name != null) {
                return new Event(name, data);
            }
        }
        return null;
    }

    /** 본문이 끝날 때까지의 이벤트 */
    List<Event> rest() {
        List<Event> events = new ArrayList<>();
        for (Event event = next(); event != null; event = next()) {
            events.add(event);
        }
        return events;
    }

    /** ping을 {@code count}번 받을 때까지 읽는다. 그 전에 본문이 끝나면 실패한다. */
    void awaitPings(int count) {
        for (int received = 0; received < count;) {
            String line = line();
            assertThat(line).as("ping을 받기 전에 끝나지 않는다").isNotNull();
            if (line.equals(": ping")) {
                received++;
            }
        }
    }

    /** 스트림이 아닌 응답의 본문 */
    String body() {
        StringBuilder body = new StringBuilder();
        for (String line = line(); line != null; line = line()) {
            body.append(line);
        }
        return body.toString();
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String rawLine() throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (int b = in.read(); b != -1 && b != '\n'; b = in.read()) {
            line.write(b);
        }
        return line.toString(StandardCharsets.US_ASCII).stripTrailing();
    }

    private int bodyByte() throws IOException {
        if (!chunked) {
            return in.read();
        }
        if (ended) {
            return -1;
        }
        if (chunkRemaining == 0) {
            String size = rawLine();
            if (size.isEmpty()) { // 앞 chunk 뒤의 줄바꿈
                size = rawLine();
            }
            chunkRemaining = size.isEmpty() ? 0 : Integer.parseInt(size, 16);
            if (chunkRemaining == 0) {
                ended = true;
                return -1;
            }
        }
        chunkRemaining--;
        return in.read();
    }
}
