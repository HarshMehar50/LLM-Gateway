package org.example.llmgateway.provider;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;
import java.util.Map;
import org.example.llmgateway.provider.GatewayProperties.Model;
import org.example.llmgateway.provider.mock.MockProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ModelCatalogTest {

    @Test
    void rejectsUnknownProviders() {
        assertThatIllegalStateException().isThrownBy(() -> catalog(new Model("nope", "x", List.of())))
                .withMessageContaining("unknown provider 'nope'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "main"})
    void rejectsFallbacksToUnknownModelsOrItself(String fallback) {
        assertThatIllegalStateException().isThrownBy(() -> catalog(new Model("mock", "x", List.of(fallback))))
                .withMessageContaining("cannot fall back to '" + fallback + "'");
    }

    private static ModelCatalog catalog(Model model) {
        return new ModelCatalog(new GatewayProperties(Map.of("main", model)), List.of(new MockProvider()));
    }
}
