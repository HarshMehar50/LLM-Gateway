package org.example.llmgateway.provider;

public record ProviderResponse(String content, FinishReason finishReason, Usage usage) {
}
