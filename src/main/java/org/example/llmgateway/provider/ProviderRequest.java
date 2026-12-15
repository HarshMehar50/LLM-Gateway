package org.example.llmgateway.provider;

import java.time.Duration;
import java.util.List;

/**
 * @param model     the provider's own model ID
 * @param maxTokens output token limit, or null for the provider's default
 * @param timeout   the longest this call may take; providers can have a lower limit of their own
 */
public record ProviderRequest(String model, List<Message> messages, Integer maxTokens, Duration timeout) {
}
