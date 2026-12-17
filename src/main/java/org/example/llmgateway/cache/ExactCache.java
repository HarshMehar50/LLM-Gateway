package org.example.llmgateway.cache;

import java.util.List;
import java.util.Optional;
import org.example.llmgateway.Hashing;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ModelCatalog.Target;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Answers to identical requests, kept in Redis per team. If Redis fails, it behaves like an empty cache. */
@Component
public class ExactCache {

    private static final Logger log = LoggerFactory.getLogger(ExactCache.class);

    /** Everything that influences the answer. The provider's model ID is included because configuration can change it. */
    private record Fingerprint(String model, String provider, String providerModel, List<Message> messages,
                               Integer maxTokens) {
    }

    private final StringRedisTemplate redis;
    private final CacheProperties properties;
    private final JsonMapper json;

    public ExactCache(StringRedisTemplate redis, CacheProperties properties, JsonMapper json) {
        this.redis = redis;
        this.properties = properties;
        this.json = json;
    }

    /** The key under which the answer to this request is kept. */
    public String key(long teamId, Target target, List<Message> messages, Integer maxTokens) {
        byte[] fingerprint = json.writeValueAsBytes(new Fingerprint(target.name(), target.provider().name(),
                target.providerModel(), messages, maxTokens));
        return "cache:exact:%d:%s".formatted(teamId, Hashing.sha256Hex(fingerprint));
    }

    public Optional<String> find(String key) {
        try {
            return Optional.ofNullable(redis.opsForValue().get(key));
        } catch (DataAccessException e) {
            log.warn("Redis failed, so the cache was not read: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public void save(String key, String content) {
        try {
            redis.opsForValue().set(key, content, properties.ttl());
        } catch (DataAccessException e) {
            log.warn("Redis failed, so an answer was not cached: {}", e.getMessage());
        }
    }
}
