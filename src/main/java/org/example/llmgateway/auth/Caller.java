package org.example.llmgateway.auth;

/**
 * Who is making a request, as established from their API key.
 *
 * @param userId null for a key that the whole team shares
 */
public record Caller(long keyId, long teamId, Long userId) {

    /** Request attribute that holds the caller on authenticated requests. */
    public static final String ATTRIBUTE = "gateway.caller";
}
