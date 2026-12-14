package org.example.llmgateway.provider;

/** Tokens as counted by the provider. Output includes any hidden reasoning tokens. */
public record Usage(long inputTokens, long outputTokens) {
}
