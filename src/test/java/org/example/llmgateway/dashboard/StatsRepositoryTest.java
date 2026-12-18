package org.example.llmgateway.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StatsRepositoryTest {

    @ParameterizedTest
    @CsvSource({"1, 5", "24, 60", "168, 360", "720, 1440"})
    void choosesBucketsSoEachWindowHasAFewDozen(int hours, int minutes) {
        Duration bucket = StatsRepository.bucketFor(hours);

        assertThat(bucket).isEqualTo(Duration.ofMinutes(minutes));
        assertThat(hours * 60 / minutes).isBetween(12, 30);
    }
}
