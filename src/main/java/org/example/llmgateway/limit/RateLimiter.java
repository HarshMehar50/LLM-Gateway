package org.example.llmgateway.limit;

import java.time.Duration;
import java.util.List;
import org.example.llmgateway.auth.Caller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/** A token bucket per API key, kept in Redis. */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    private static final RedisScript<Long> TAKE_TOKEN =
            RedisScript.of(new ClassPathResource("token-bucket.lua"), Long.class);

    private final StringRedisTemplate redis;
    private final RateLimitProperties defaults;

    public RateLimiter(StringRedisTemplate redis, RateLimitProperties defaults) {
        this.redis = redis;
        this.defaults = defaults;
    }

    /**
     * Counts one request. If Redis fails, the request is let through: no limit for a while is better than no gateway.
     *
     * @throws RateLimitExceededException if the key has used up its limit
     */
    public void check(Caller caller) {
        int perMinute = caller.requestsPerMinute() == null ? defaults.requestsPerMinute() : caller.requestsPerMinute();
        int burst = caller.burst() == null ? defaults.burst() : caller.burst();
        long waitMillis;
        try {
            waitMillis = redis.execute(TAKE_TOKEN, List.of("rate-limit:" + caller.keyId()),
                    String.valueOf(burst), String.valueOf(perMinute));
        } catch (DataAccessException e) {
            log.warn("Redis failed, so key {} is not being rate limited: {}", caller.keyId(), e.getMessage());
            return;
        }
        if (waitMillis > 0) {
            throw new RateLimitExceededException(perMinute, Duration.ofMillis(waitMillis));
        }
    }
}
