package org.example.llmgateway.limit;

import java.time.Duration;

public class RateLimitExceededException extends RuntimeException {

    private final Duration retryAfter;

    public RateLimitExceededException(int requestsPerMinute, Duration retryAfter) {
        super("This API key is over its limit of %d requests per minute".formatted(requestsPerMinute));
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
