package org.example.llmgateway.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DifficultyEstimatorTest {

    private record Prompt(String split, boolean hard, String text) {
    }

    private final DifficultyEstimator estimator = new DifficultyEstimator();

    /** Both halves scored 39 of 40 when the rules were written. */
    @ParameterizedTest
    @ValueSource(strings = {"tune", "check"})
    void judgesLabelledPromptsCorrectly(String split) throws IOException {
        List<Prompt> prompts = prompts(split);

        List<String> mistakes = prompts.stream()
                .filter(prompt -> estimator.estimate(prompt.text()).hard() != prompt.hard())
                .map(Prompt::text).toList();

        assertThat(prompts).hasSize(40);
        assertThat(mistakes).hasSizeLessThanOrEqualTo(2);
    }

    @Test
    void longPromptsAreHardUnlessTheTaskIsSimple() {
        String text = "The garden was quiet that morning. ".repeat(60);

        assertThat(estimator.estimate(text).hard()).isTrue();
        assertThat(estimator.estimate("Summarize this: " + text).hard()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "select ", "; ", "a", "write ", "1"})
    void staysFastOnHugeRepetitivePrompts(String part) {
        String huge = part.repeat(1_000_000);

        assertTimeout(Duration.ofSeconds(2), () -> estimator.estimate(huge));
    }

    private static List<Prompt> prompts(String split) throws IOException {
        try (InputStream in = DifficultyEstimatorTest.class.getResourceAsStream("/routing-prompts.tsv")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.startsWith("#"))
                    .map(line -> line.split("\t"))
                    .map(parts -> new Prompt(parts[0], parts[1].equals("hard"), parts[2].replace("\\n", "\n")))
                    .filter(prompt -> prompt.split().equals(split))
                    .toList();
        }
    }
}
