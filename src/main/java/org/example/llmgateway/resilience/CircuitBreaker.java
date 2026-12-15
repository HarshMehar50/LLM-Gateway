package org.example.llmgateway.resilience;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;

/**
 * Blocks calls to a model after too many failures in a row. Once the open period is over, one call is let through as a
 * trial: success closes the circuit, failure keeps it open for another period.
 */
class CircuitBreaker {

    private final int failureThreshold;
    private final Duration openDuration;
    private final InstantSource clock;

    private int failuresInARow;
    private Instant openUntil = Instant.MIN;

    CircuitBreaker(int failureThreshold, Duration openDuration, InstantSource clock) {
        this.failureThreshold = failureThreshold;
        this.openDuration = openDuration;
        this.clock = clock;
    }

    synchronized boolean allowsCall() {
        if (failuresInARow < failureThreshold) {
            return true;
        }
        Instant now = clock.instant();
        if (now.isBefore(openUntil)) {
            return false;
        }
        // This call is the trial. Everyone else waits another period, even if the trial never reports back.
        openUntil = now.plus(openDuration);
        return true;
    }

    synchronized void recordSuccess() {
        failuresInARow = 0;
    }

    synchronized void recordFailure() {
        failuresInARow++;
        if (failuresInARow >= failureThreshold) {
            openUntil = clock.instant().plus(openDuration);
        }
    }

    synchronized Duration timeUntilTrial() {
        Instant now = clock.instant();
        return now.isBefore(openUntil) ? Duration.between(now, openUntil) : Duration.ZERO;
    }
}
