package org.example.llmgateway.auth;

import java.time.OffsetDateTime;

/**
 * What is known about a key, without the key itself.
 *
 * @param userId null for a key that the whole team shares
 */
public record ApiKey(long id, long teamId, Long userId, String name, String keyPrefix, OffsetDateTime createdAt,
                     OffsetDateTime revokedAt) {
}
