package org.example.llmgateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Checks that the infrastructure the gateway depends on actually works. */
@SpringBootTest
@Import(TestInfrastructure.class)
class LlmGatewayApplicationTests {

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void postgresIsReachable() {
        assertThat(jdbc.sql("select 1").query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void redisIsReachable() {
        assertThat(redis.execute(RedisConnectionCommands::ping, true)).isEqualTo("PONG");
    }
}
