package org.example.llmgateway.provider;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Resolves gateway model names. Refuses to start if a model names a provider or fallback that does not exist. */
@Component
public class ModelCatalog {

    /** A gateway model name resolved to a provider and that provider's model ID. */
    public record Target(String name, ChatProvider provider, String providerModel, List<String> fallbacks) {
    }

    private final Map<String, Target> targets = new TreeMap<>();

    public ModelCatalog(GatewayProperties properties, List<ChatProvider> providers) {
        Map<String, ChatProvider> byName = providers.stream()
                .collect(Collectors.toMap(ChatProvider::name, Function.identity()));
        properties.models().forEach((name, model) -> {
            ChatProvider provider = byName.get(model.provider());
            if (provider == null) {
                throw new IllegalStateException("Model '%s' uses unknown provider '%s'. Known providers: %s"
                        .formatted(name, model.provider(), byName.keySet()));
            }
            targets.put(name, new Target(name, provider, model.providerModel(), model.fallbacks()));
        });
        targets.values().forEach(target -> target.fallbacks().forEach(fallback -> {
            if (!targets.containsKey(fallback) || fallback.equals(target.name())) {
                throw new IllegalStateException("Model '%s' cannot fall back to '%s'. Known models: %s"
                        .formatted(target.name(), fallback, targets.keySet()));
            }
        }));
    }

    public boolean contains(String name) {
        return targets.containsKey(name);
    }

    public Target resolve(String name) {
        Target target = targets.get(name);
        if (target == null) {
            throw new UnknownModelException(name, targets.keySet());
        }
        return target;
    }
}
