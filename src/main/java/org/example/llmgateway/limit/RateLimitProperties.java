package org.example.llmgateway.limit;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The limit for keys without one of their own.
 *
 * @param requestsPerMinute sustained rate
 * @param burst             requests that can be made at once after a quiet period
 */
@Validated
@ConfigurationProperties("gateway.rate-limit")
public record RateLimitProperties(@Min(1) int requestsPerMinute, @Min(1) int burst) {
}
