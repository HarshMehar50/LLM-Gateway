package org.example.llmgateway.limit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.example.llmgateway.TestInfrastructure;
import org.example.llmgateway.auth.Caller;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

@SpringBootTest
@Import(TestInfrastructure.class)
class RateLimiterTest {

    @Autowired
    private RateLimiter limiter;

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void concurrentRequestsNeverExceedTheLimit() {
        Caller caller = caller(1, 10);
        AtomicInteger allowed = new AtomicInteger();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 200; i++) {
                executor.submit(() -> {
                    limiter.check(caller);
                    allowed.incrementAndGet();
                });
            }
        }

        assertThat(allowed).hasValue(10);
    }

    @Test
    void refillsAfterTheWaitItAnnounced() throws InterruptedException {
        Caller caller = caller(120, 1); // one every 500 ms
        limiter.check(caller);

        RateLimitExceededException e = exceeded(caller);

        assertThat(e.retryAfter()).isBetween(Duration.ofMillis(1), Duration.ofMillis(500));
        Thread.sleep(e.retryAfter().plusMillis(5));
        assertThatCode(() -> limiter.check(caller)).doesNotThrowAnyException();
    }

    @Test
    void quietPeriodsDoNotSaveUpMoreThanTheBurst() {
        Caller caller = caller(60, 2);
        long anHourAgo = System.currentTimeMillis() - Duration.ofHours(1).toMillis();
        redis.opsForHash().putAll("rate-limit:" + caller.keyId(),
                Map.of("tokens", "0", "updated", String.valueOf(anHourAgo)));

        limiter.check(caller);
        limiter.check(caller);
        assertThat(exceeded(caller)).isNotNull();
    }

    @Test
    void keysDoNotShareALimit() {
        Caller first = caller(1, 1);
        limiter.check(first);
        assertThat(exceeded(first)).isNotNull();

        assertThatCode(() -> limiter.check(caller(1, 1))).doesNotThrowAnyException();
    }

    @Test
    void usesTheDefaultForKeysWithoutTheirOwnLimit() {
        Caller caller = caller(null, null);
        for (int i = 0; i < 10; i++) {
            limiter.check(caller);
        }

        assertThat(exceeded(caller)).hasMessageContaining("60 requests per minute");
    }

    @Test
    void unusedBucketsExpire() {
        Caller caller = caller(60, 10);
        limiter.check(caller);

        assertThat(redis.getExpire("rate-limit:" + caller.keyId())).isBetween(1L, 11L);
    }

    @Test
    void letsRequestsThroughWhenRedisIsDown() {
        var nowhere = new LettuceConnectionFactory("127.0.0.1", 1);
        nowhere.afterPropertiesSet();
        nowhere.start();
        try {
            var limiter = new RateLimiter(new StringRedisTemplate(nowhere), new RateLimitProperties(1, 1));

            assertThatCode(() -> {
                limiter.check(caller(null, null));
                limiter.check(caller(null, null));
            }).doesNotThrowAnyException();
        } finally {
            nowhere.destroy();
        }
    }

    private RateLimitExceededException exceeded(Caller caller) {
        return catchThrowableOfType(RateLimitExceededException.class, () -> limiter.check(caller));
    }

    private static Caller caller(Integer requestsPerMinute, Integer burst) {
        return new Caller(ThreadLocalRandom.current().nextLong(1_000_000, Long.MAX_VALUE), 1, null,
                requestsPerMinute, burst);
    }
}
