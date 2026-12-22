package org.example.llmgateway.provider;

import java.time.Duration;
import java.util.Optional;

// A failed provider call. The message is shown to API callers, so it must not contain secrets.
public class ProviderException extends RuntimeException {

    public enum Kind {
        TIMEOUT(true),
        RATE_LIMITED(true),

        UNAVAILABLE(true),

        INVALID_REQUEST(false),

        MISCONFIGURED(false);

        private final boolean retryable;

        Kind(boolean retryable) {
            this.retryable = retryable;
        }
    }

    private final Kind kind;
    private final Duration retryAfter;

    public ProviderException(Kind kind, String message) {
        this(kind, message, null, null);
    }

    public ProviderException(Kind kind, String message, Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.retryAfter = retryAfter;
    }

    public Kind kind() {
        return kind;
    }

    public boolean isRetryable() {
        return kind.retryable;
    }

    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
