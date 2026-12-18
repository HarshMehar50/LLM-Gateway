package org.example.llmgateway.requestlog;

import org.example.llmgateway.cache.CachingChatService.Reply;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.resilience.ChatFailedException;
import org.example.llmgateway.resilience.ResilientChatService.Answer;

/** Collects what happens to one request while it is handled, to be logged at the end. */
public class RequestTrace {

    /** Request attribute that holds the trace. */
    public static final String ATTRIBUTE = "gateway.trace";

    private final long startNanos = System.nanoTime();

    String requestedModel;
    String routing;
    String answeredModel;
    String provider;
    String providerModel;
    String finishReason;
    Long inputTokens;
    Long outputTokens;
    int attempts;
    String error;
    String cacheResult;

    /** @param routing the choice of smart routing, or null if the caller named the model */
    public void requested(String model, String routing) {
        requestedModel = model;
        this.routing = routing;
    }

    public void answered(Reply reply) {
        Answer answer = reply.answer();
        ProviderResponse response = answer.response();
        answeredModel = answer.target().name();
        provider = answer.target().provider().name();
        providerModel = answer.target().providerModel();
        finishReason = response.finishReason().name();
        inputTokens = response.usage().inputTokens();
        outputTokens = response.usage().outputTokens();
        attempts = answer.attempts();
        cacheResult = reply.cacheResult().name();
    }

    public void failed(ChatFailedException e) {
        attempts = e.attempts();
        error = e.failure().kind().name();
    }

    long elapsedMillis() {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
