package org.example.llmgateway.provider;

import java.util.Collection;

public class UnknownModelException extends RuntimeException {

    public UnknownModelException(String name, Collection<String> available) {
        super("Unknown model '%s'. Available models: %s".formatted(name, String.join(", ", available)));
    }
}
