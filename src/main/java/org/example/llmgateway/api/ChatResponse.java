package org.example.llmgateway.api;

import org.example.llmgateway.provider.FinishReason;
import org.example.llmgateway.provider.Usage;

/**
 * @param model         the gateway model that answered; differs from the requested one after a fallback
 * @param provider      the provider that answered
 * @param providerModel the provider's own model ID
 */
public record ChatResponse(String model, String provider, String providerModel, String content,
                           FinishReason finishReason, Usage usage) {
}
