package org.example.llmgateway.provider;

import java.util.List;

/**
 * @param model     the provider's own model ID
 * @param maxTokens output token limit, or null for the provider's default
 */
public record ProviderRequest(String model, List<Message> messages, Integer maxTokens) {
}
