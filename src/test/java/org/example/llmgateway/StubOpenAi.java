package org.example.llmgateway;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** A local HTTP server standing in for OpenAI. Answers with whatever was set last and records the request. */
public class StubOpenAi implements AutoCloseable {

    public static final String SUCCESS = """
            {"id": "chatcmpl-1", "object": "chat.completion", "choices": [{"index": 0, "finish_reason": "stop",
              "message": {"role": "assistant", "content": "Paris", "refusal": null}}],
             "usage": {"prompt_tokens": 12, "completion_tokens": 3, "total_tokens": 15}}""";

    private final HttpServer server;
    private volatile int status = 200;
    private volatile String body = SUCCESS;
    private volatile Map<String, String> headers = Map.of();
    private volatile String failingModel;
    private volatile Duration delay = Duration.ZERO;
    private final AtomicInteger requestCount = new AtomicInteger();
    private volatile String lastBody;
    private volatile String lastAuthorization;

    public StubOpenAi() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/v1/chat/completions", exchange -> {
            requestCount.incrementAndGet();
            lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastAuthorization = exchange.getRequestHeaders().getFirst("Authorization");
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (failingModel != null && lastBody.contains("\"" + failingModel + "\"")) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
                return;
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            headers.forEach(exchange.getResponseHeaders()::set);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    public void respond(int status, String body, Map<String, String> headers) {
        this.status = status;
        this.body = body;
        this.headers = headers;
        this.failingModel = null;
    }

    /** Answers 503 to calls for this model, until the next call to respond. */
    public void failModel(String model) {
        this.failingModel = model;
    }

    public void delay(Duration delay) {
        this.delay = delay;
    }

    public int requestCount() {
        return requestCount.get();
    }

    public String lastBody() {
        return lastBody;
    }

    public String lastAuthorization() {
        return lastAuthorization;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
