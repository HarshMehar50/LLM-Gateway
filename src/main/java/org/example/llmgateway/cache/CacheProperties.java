package org.example.llmgateway.cache;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param ttl how long an answer is kept */
@Validated
@ConfigurationProperties("gateway.cache")
public record CacheProperties(@NotNull @DurationMin(seconds = 1) Duration ttl) {
}
