package org.example.llmgateway.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ModelCatalog.Target;
import org.example.llmgateway.provider.Role;
import org.example.llmgateway.provider.mock.MockProvider;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

class ExactCacheTest {

    private static final Target TARGET = target("m", "v1");

    private final ExactCache cache = new ExactCache(new StringRedisTemplate(),
            new CacheProperties(Duration.ofMinutes(1)), new JsonMapper());

    @Test
    void identicalRequestsShareAKey() {
        assertThat(cache.key(1, TARGET, hello(), 10)).isEqualTo(cache.key(1, target("m", "v1"), hello(), 10));
    }

    @Test
    void everythingThatChangesTheAnswerChangesTheKey() {
        Message system = new Message(Role.SYSTEM, "Be brief.");
        Message user = new Message(Role.USER, "hello");

        assertThat(List.of(
                cache.key(1, TARGET, hello(), 10),
                cache.key(2, TARGET, hello(), 10),
                cache.key(1, target("other", "v1"), hello(), 10),
                cache.key(1, target("m", "v2"), hello(), 10),
                cache.key(1, TARGET, hello(), 11),
                cache.key(1, TARGET, hello(), null),
                cache.key(1, TARGET, List.of(new Message(Role.USER, "Hello")), 10),
                cache.key(1, TARGET, List.of(new Message(Role.ASSISTANT, "hello")), 10),
                cache.key(1, TARGET, List.of(system, user), 10),
                cache.key(1, TARGET, List.of(user, user), 10))).doesNotHaveDuplicates();
    }

    @Test
    void behavesLikeAnEmptyCacheWhenRedisIsDown() {
        var nowhere = new LettuceConnectionFactory("127.0.0.1", 1);
        nowhere.afterPropertiesSet();
        nowhere.start();
        try {
            var cache = new ExactCache(new StringRedisTemplate(nowhere), new CacheProperties(Duration.ofMinutes(1)),
                    new JsonMapper());

            cache.save("key", "answer");
            assertThat(cache.find("key")).isEmpty();
        } finally {
            nowhere.destroy();
        }
    }

    private static List<Message> hello() {
        return List.of(new Message(Role.USER, "hello"));
    }

    private static Target target(String name, String providerModel) {
        return new Target(name, new MockProvider(), providerModel, List.of());
    }
}
