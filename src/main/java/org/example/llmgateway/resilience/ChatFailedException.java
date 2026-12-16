package org.example.llmgateway.resilience;

import org.example.llmgateway.provider.ProviderException;

/** No model could answer. Carries the failure to report and how many provider calls were made. */
public class ChatFailedException extends RuntimeException {

    private final int attempts;

    ChatFailedException(ProviderException failure, int attempts) {
        super(failure.getMessage(), failure);
        this.attempts = attempts;
    }

    public ProviderException failure() {
        return (ProviderException) getCause();
    }

    public int attempts() {
        return attempts;
    }
}
