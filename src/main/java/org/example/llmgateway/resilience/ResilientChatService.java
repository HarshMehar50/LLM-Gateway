package org.example.llmgateway.resilience;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ModelCatalog;
import org.example.llmgateway.provider.ModelCatalog.Target;
import org.example.llmgateway.provider.ProviderException;
import org.example.llmgateway.provider.ProviderException.Kind;
import org.example.llmgateway.provider.ProviderRequest;
import org.example.llmgateway.provider.ProviderResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Answers a chat request despite provider failures: retries the requested model, then works through its fallbacks.
 * If everything fails, the caller gets the error of the model they asked for.
 */
@Service
public class ResilientChatService {

    /**
     * @param target   the model that answered, which is not the requested one after a fallback
     * @param attempts provider calls made, over all models
     */
    public record Answer(Target target, ProviderResponse response, int attempts) {
    }

    /** One caller's request on its way through the models. */
    private static class Call {

        private final List<Message> messages;
        private final Integer maxTokens;
        private final Instant deadline;
        private int attempts;

        private Call(List<Message> messages, Integer maxTokens, Instant deadline) {
            this.messages = messages;
            this.maxTokens = maxTokens;
            this.deadline = deadline;
        }
    }

    /** With less time than this left, an attempt is not worth starting. */
    private static final Duration SHORTEST_ATTEMPT = Duration.ofSeconds(1);

    private static final Logger log = LoggerFactory.getLogger(ResilientChatService.class);

    private final ModelCatalog catalog;
    private final ResilienceProperties properties;
    private final InstantSource clock;
    private final Sleeper sleeper;
    private final Map<String, CircuitBreaker> circuits = new ConcurrentHashMap<>();

    @Autowired
    public ResilientChatService(ModelCatalog catalog, ResilienceProperties properties) {
        this(catalog, properties, InstantSource.system(), Thread::sleep);
    }

    ResilientChatService(ModelCatalog catalog, ResilienceProperties properties, InstantSource clock, Sleeper sleeper) {
        this.catalog = catalog;
        this.properties = properties;
        this.clock = clock;
        this.sleeper = sleeper;
    }

    /** @throws ChatFailedException if no model could answer */
    public Answer chat(String model, List<Message> messages, Integer maxTokens) {
        Target requested = catalog.resolve(model);
        Call call = new Call(messages, maxTokens, clock.instant().plus(properties.deadline()));
        try {
            return callWithFallbacks(requested, call);
        } catch (ProviderException e) {
            throw new ChatFailedException(e, call.attempts);
        }
    }

    private Answer callWithFallbacks(Target requested, Call call) {
        ProviderException failure;
        try {
            return callWithRetries(requested, call);
        } catch (ProviderException e) {
            if (!e.isRetryable()) {
                throw e;
            }
            failure = e;
        }
        for (String fallbackName : requested.fallbacks()) {
            if (timeLeft(call).compareTo(SHORTEST_ATTEMPT) < 0) {
                log.warn("No time left to fall back from {} to {}", requested.name(), fallbackName);
                break;
            }
            log.warn("Falling back from {} to {}: {}", requested.name(), fallbackName, failure.getMessage());
            try {
                return callWithRetries(catalog.resolve(fallbackName), call);
            } catch (ProviderException e) {
                // Even a rejected request moves on here: it may be fine for the model that the caller asked for.
                log.warn("Fallback {} failed: {}", fallbackName, e.getMessage());
            }
        }
        throw failure;
    }

    private Answer callWithRetries(Target target, Call call) {
        CircuitBreaker circuit = circuits.computeIfAbsent(target.name(), name -> new CircuitBreaker(
                properties.circuitFailureThreshold(), properties.circuitOpenDuration(), clock));
        ProviderException failure = null;
        for (int attempt = 1; attempt <= properties.maxAttempts(); attempt++) {
            if (failure != null && !waitBeforeRetry(attempt, failure, call)) {
                break;
            }
            if (!circuit.allowsCall()) {
                if (failure == null) {
                    failure = new ProviderException(Kind.UNAVAILABLE,
                            "Model '%s' is paused after repeated failures".formatted(target.name()),
                            circuit.timeUntilTrial(), null);
                }
                break;
            }
            call.attempts++;
            try {
                ProviderResponse response = target.provider().chat(
                        new ProviderRequest(target.providerModel(), call.messages, call.maxTokens, timeLeft(call)));
                circuit.recordSuccess();
                return new Answer(target, response, call.attempts);
            } catch (ProviderException e) {
                if (!e.isRetryable()) {
                    // The provider is up, it just said no.
                    circuit.recordSuccess();
                    throw e;
                }
                circuit.recordFailure();
                log.warn("Attempt {} of {} on {} failed: {}", attempt, properties.maxAttempts(), target.name(),
                        e.getMessage());
                failure = e;
            }
        }
        throw failure;
    }

    /** Returns false, without waiting, if the retry would come too late to be useful. */
    private boolean waitBeforeRetry(int attempt, ProviderException failure, Call call) {
        Duration wait = backoff(attempt - 1);
        Duration requested = failure.retryAfter().orElse(Duration.ZERO);
        if (requested.compareTo(properties.maxBackoff()) > 0) {
            return false;
        }
        if (requested.compareTo(wait) > 0) {
            wait = requested;
        }
        if (timeLeft(call).minus(wait).compareTo(SHORTEST_ATTEMPT) < 0) {
            return false;
        }
        try {
            sleeper.sleep(wait);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProviderException(Kind.UNAVAILABLE, "The gateway is shutting down", null, e);
        }
    }

    /** Doubles with each retry. The random half keeps many callers from retrying at the same moment. */
    private Duration backoff(int retry) {
        long full = Math.min(properties.maxBackoff().toMillis(),
                properties.initialBackoff().toMillis() << Math.min(retry - 1, 20));
        return Duration.ofMillis(full / 2 + ThreadLocalRandom.current().nextLong(full / 2 + 1));
    }

    private Duration timeLeft(Call call) {
        return Duration.between(clock.instant(), call.deadline);
    }
}
