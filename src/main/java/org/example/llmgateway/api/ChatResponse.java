package org.example.llmgateway.api;

import org.example.llmgateway.cache.CacheResult;
import org.example.llmgateway.provider.FinishReason;
import org.example.llmgateway.provider.Usage;

/**
 * @param model         the gateway model that answered; differs from the requested one after a fallback or
 *                      smart routing
 * @param provider      the provider that answered
 * @param providerModel the provider's own model ID
 * @param usage         tokens used by this request; none if the answer came from the cache
 */
public record ChatResponse(String model, String provider, String providerModel, String content,
                           FinishReason finishReason, Usage usage, CacheResult cache) {
}
