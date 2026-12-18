package org.example.llmgateway.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.example.llmgateway.provider.GatewayProperties;
import org.example.llmgateway.provider.GatewayProperties.Model;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ModelCatalog;
import org.example.llmgateway.provider.Role;
import org.example.llmgateway.provider.mock.MockProvider;
import org.example.llmgateway.routing.PromptRouter.Route;
import org.junit.jupiter.api.Test;

class PromptRouterTest {

    private static final Message HARD = new Message(Role.USER, "Prove that there are infinitely many primes");
    private static final Message EASY = new Message(Role.USER, "Now say it in one sentence");
    private static final Message ANSWER = new Message(Role.ASSISTANT, "Prove it like this: ...");

    private final PromptRouter router = new PromptRouter(new RoutingProperties("small", "big"),
            catalog("small", "big"));

    @Test
    void aNamedModelAlwaysWins() {
        assertThat(router.route("small", List.of(HARD))).isEqualTo(new Route("small", null));
    }

    @Test
    void choosesByTheLastMessage() {
        assertThat(router.route("auto", List.of(HARD))).isEqualTo(new Route("big", "big: reasoning"));
        assertThat(router.route("auto", List.of(EASY))).isEqualTo(new Route("small", "small: nothing hard found"));
    }

    @Test
    void staysOnThePowerfulModelForFollowUps() {
        assertThat(router.route("auto", List.of(HARD, ANSWER, EASY)))
                .isEqualTo(new Route("big", "big: follow-up to a hard message"));
    }

    @Test
    void onlyWhatTheUserWroteCounts() {
        Message system = new Message(Role.SYSTEM, "You analyze code step by step");

        assertThat(router.route("auto", List.of(system, EASY, ANSWER, EASY)).model()).isEqualTo("small");
    }

    @Test
    void refusesToStartWithABrokenSetup() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new PromptRouter(new RoutingProperties("small", "missing"), catalog("small")))
                .withMessageContaining("missing");
        assertThatIllegalStateException()
                .isThrownBy(() -> new PromptRouter(new RoutingProperties("small", "small"), catalog("small", "auto")))
                .withMessageContaining("auto");
    }

    private static ModelCatalog catalog(String... names) {
        Map<String, Model> models = new HashMap<>();
        for (String name : names) {
            models.put(name, new Model("mock", "mock-1", List.of()));
        }
        return new ModelCatalog(new GatewayProperties(models), List.of(new MockProvider()));
    }
}
