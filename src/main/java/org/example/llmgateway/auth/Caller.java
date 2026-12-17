package org.example.llmgateway.auth;

/**
 * Who is making a request, as established from their API key.
 *
 * @param userId            null for a key that the whole team shares
 * @param requestsPerMinute the key's own rate limit, or null for the default
 * @param burst             the key's own burst size, or null for the default
 */
public record Caller(long keyId, long teamId, Long userId, Integer requestsPerMinute, Integer burst) {

    /** Request attribute that holds the caller on authenticated requests. */
    public static final String ATTRIBUTE = "gateway.caller";
}
