package org.example.llmgateway.provider;

import java.time.Duration;
import java.util.Optional;

/** A failed provider call. The message is shown to API callers, so it must not contain secrets. */
public class ProviderException extends RuntimeException {

    public enum Kind {
        TIMEOUT(true),
        RATE_LIMITED(true),
        /** Server errors, connection failures and unreadable responses. */
        UNAVAILABLE(true),
        /** The provider rejected what the caller sent. */
        INVALID_REQUEST(false),
        /** The gateway's own setup is wrong: key, quota or model ID. */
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

    /** Whether the same request could succeed if sent again. */
    public boolean isRetryable() {
        return kind.retryable;
    }

    /** How long the provider asked us to wait, if it said. */
    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
