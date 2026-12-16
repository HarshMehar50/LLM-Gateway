package org.example.llmgateway.auth;

import java.time.OffsetDateTime;

/**
 * What is known about a key, without the key itself.
 *
 * @param userId            null for a key that the whole team shares
 * @param requestsPerMinute null for the gateway's default rate limit
 * @param burst             null for the gateway's default burst size
 */
public record ApiKey(long id, long teamId, Long userId, String name, String keyPrefix, OffsetDateTime createdAt,
                     OffsetDateTime revokedAt, Integer requestsPerMinute, Integer burst) {
}
