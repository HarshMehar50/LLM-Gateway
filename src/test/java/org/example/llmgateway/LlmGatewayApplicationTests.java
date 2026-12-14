package org.example.llmgateway;

import static org.assertj.core.api.Assertions.assertThat;

import dev.langchain4j.model.embedding.onnx.allminilml6v2q.AllMiniLmL6V2QuantizedEmbeddingModel;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.RedisCallback;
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
    void redisSupportsVectorIndexes() {
        Object reply = redis.execute((RedisCallback<Object>) connection -> connection.execute("FT.CREATE",
                args("smoke-idx", "ON", "HASH", "PREFIX", "1", "smoke:", "SCHEMA", "embedding", "VECTOR", "HNSW", "6",
                        "TYPE", "FLOAT32", "DIM", "384", "DISTANCE_METRIC", "COSINE")));

        assertThat(new String((byte[]) reply, StandardCharsets.UTF_8)).isEqualTo("OK");
    }

    @Test
    void localEmbeddingModelLoads() {
        assertThat(new AllMiniLmL6V2QuantizedEmbeddingModel().embed("How do refunds work?").content().dimension())
                .isEqualTo(384);
    }

    private static byte[][] args(String... values) {
        byte[][] bytes = new byte[values.length][];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = values[i].getBytes(StandardCharsets.UTF_8);
        }
        return bytes;
    }
}
