package org.example.llmgateway.routing;

import java.util.List;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ModelCatalog;
import org.example.llmgateway.provider.Role;
import org.springframework.stereotype.Component;

/** Chooses a model for callers who ask for {@value #AUTO}. Any other model name is left as it is. */
@Component
public class PromptRouter {

    public static final String AUTO = "auto";

    /** @param reason the choice and what led to it, or null if the caller named the model */
    public record Route(String model, String reason) {
    }

    private final RoutingProperties properties;
    private final DifficultyEstimator estimator = new DifficultyEstimator();

    public PromptRouter(RoutingProperties properties, ModelCatalog catalog) {
        for (String model : List.of(properties.easyModel(), properties.hardModel())) {
            if (!catalog.contains(model)) {
                throw new IllegalStateException("gateway.routing names the unknown model '%s'".formatted(model));
            }
        }
        if (catalog.contains(AUTO)) {
            throw new IllegalStateException("No model can be called 'auto', that name is for smart routing");
        }
        this.properties = properties;
    }

    public Route route(String model, List<Message> messages) {
        if (!model.equals(AUTO)) {
            return new Route(model, null);
        }
        Difficulty last = estimator.estimate(messages.getLast().content());
        if (last.hard()) {
            return hard(String.join(", ", last.signals()));
        }
        // "Now make it shorter" looks easy, but needs the model that can follow what came before.
        boolean followsHardMessage = messages.stream().limit(messages.size() - 1L)
                .filter(message -> message.role() == Role.USER)
                .anyMatch(message -> estimator.estimate(message.content()).hard());
        if (followsHardMessage) {
            return hard("follow-up to a hard message");
        }
        String signals = last.signals().isEmpty() ? "nothing hard found" : String.join(", ", last.signals());
        return new Route(properties.easyModel(), properties.easyModel() + ": " + signals);
    }

    private Route hard(String reason) {
        return new Route(properties.hardModel(), properties.hardModel() + ": " + reason);
    }
}
