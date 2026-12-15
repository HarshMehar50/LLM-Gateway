package org.example.llmgateway.resilience;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param maxAttempts             tries per model, including the first
 * @param initialBackoff          wait before the first retry; doubles for each one after that
 * @param maxBackoff              longest wait; if a provider asks for more, the next model is used instead
 * @param deadline                time limit for a whole request, over all attempts and models
 * @param circuitFailureThreshold failures in a row after which a model is skipped
 * @param circuitOpenDuration     how long a model is skipped before it is tried again
 */
@Validated
@ConfigurationProperties("gateway.resilience")
public record ResilienceProperties(@Min(1) int maxAttempts, @NotNull Duration initialBackoff,
                                   @NotNull Duration maxBackoff, @NotNull Duration deadline,
                                   @Min(1) int circuitFailureThreshold, @NotNull Duration circuitOpenDuration) {
}
