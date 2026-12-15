package org.example.llmgateway.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CircuitBreakerTest {

    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final CircuitBreaker circuit = new CircuitBreaker(2, Duration.ofSeconds(30), () -> now);

    @Test
    void opensAfterFailuresInARow() {
        circuit.recordFailure();
        assertThat(circuit.allowsCall()).isTrue();

        circuit.recordFailure();
        assertThat(circuit.allowsCall()).isFalse();
        assertThat(circuit.timeUntilTrial()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void successResetsTheCount() {
        circuit.recordFailure();
        circuit.recordSuccess();
        circuit.recordFailure();

        assertThat(circuit.allowsCall()).isTrue();
    }

    @Test
    void letsOneTrialThroughAndClosesWhenItSucceeds() {
        open();
        now = now.plusSeconds(30);

        assertThat(circuit.allowsCall()).isTrue();
        assertThat(circuit.allowsCall()).isFalse();

        circuit.recordSuccess();
        assertThat(circuit.allowsCall()).isTrue();
    }

    @Test
    void staysOpenWhenTheTrialFails() {
        open();
        now = now.plusSeconds(30);
        circuit.allowsCall();
        circuit.recordFailure();

        now = now.plusSeconds(29);
        assertThat(circuit.allowsCall()).isFalse();
        now = now.plusSeconds(1);
        assertThat(circuit.allowsCall()).isTrue();
    }

    private void open() {
        circuit.recordFailure();
        circuit.recordFailure();
    }
}
