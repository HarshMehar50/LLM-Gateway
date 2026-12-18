package org.example.llmgateway.requestlog;

import java.time.OffsetDateTime;

/** One logged request, with the team and user its key belongs to. Prompts and answers are never logged. */
public record LogEntry(long id, OffsetDateTime createdAt, long apiKeyId, long teamId, Long userId,
                       String requestedModel, String answeredModel, String provider, String providerModel,
                       String finishReason, Long inputTokens, Long outputTokens, int attempts, int status,
                       String error, long latencyMs, String cacheResult, String routing) {
}
