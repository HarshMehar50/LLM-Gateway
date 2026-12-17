package org.example.llmgateway.cache;

import java.util.List;
import java.util.Optional;
import org.example.llmgateway.provider.FinishReason;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ModelCatalog;
import org.example.llmgateway.provider.ModelCatalog.Target;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.provider.Usage;
import org.example.llmgateway.resilience.ResilientChatService;
import org.example.llmgateway.resilience.ResilientChatService.Answer;
import org.springframework.stereotype.Service;

/** Answers from the cache where possible, and calls a model otherwise. */
@Service
public class CachingChatService {

    public record Reply(Answer answer, CacheResult cacheResult) {
    }

    private static final Usage NO_TOKENS = new Usage(0, 0);

    private final ModelCatalog catalog;
    private final ExactCache exactCache;
    private final ResilientChatService models;

    public CachingChatService(ModelCatalog catalog, ExactCache exactCache, ResilientChatService models) {
        this.catalog = catalog;
        this.exactCache = exactCache;
        this.models = models;
    }

    /**
     * @param useCache if false, the cache is neither read nor filled
     * @throws org.example.llmgateway.resilience.ChatFailedException if no model could answer
     */
    public Reply chat(long teamId, String model, List<Message> messages, Integer maxTokens, boolean useCache) {
        if (!useCache) {
            return new Reply(models.chat(model, messages, maxTokens), CacheResult.BYPASS);
        }
        Target requested = catalog.resolve(model);
        String key = exactCache.key(teamId, requested, messages, maxTokens);
        Optional<String> cached = exactCache.find(key);
        if (cached.isPresent()) {
            var response = new ProviderResponse(cached.get(), FinishReason.STOP, NO_TOKENS);
            return new Reply(new Answer(requested, response, 0), CacheResult.EXACT);
        }
        Answer answer = models.chat(model, messages, maxTokens);
        if (isWorthKeeping(answer, requested)) {
            exactCache.save(key, answer.response().content());
        }
        return new Reply(answer, CacheResult.MISS);
    }

    /**
     * Only complete answers are kept, not refusals or truncated ones. Answers of a fallback model aren't kept either,
     * or they would go on replacing those of the requested model after it has recovered.
     */
    private static boolean isWorthKeeping(Answer answer, Target requested) {
        return answer.response().finishReason() == FinishReason.STOP
                && !answer.response().content().isBlank()
                && answer.target().name().equals(requested.name());
    }
}
