package org.example.llmgateway.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.example.llmgateway.StubOpenAi;
import org.example.llmgateway.TestInfrastructure;
import org.example.llmgateway.auth.AccountRepository;
import org.example.llmgateway.auth.ApiKeyService;
import org.example.llmgateway.requestlog.LogEntry;
import org.example.llmgateway.requestlog.RequestLogRepository;
import org.example.llmgateway.requestlog.RequestLogRepository.Filter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Every test has a team of its own, and so an empty cache. */
@SpringBootTest(properties = {
        "gateway.resilience.initial-backoff=1ms",
        "gateway.resilience.circuit-failure-threshold=1000"})
@AutoConfigureMockMvc
@Import(TestInfrastructure.class)
class ChatCacheTest {

    private static final StubOpenAi openAi = new StubOpenAi();

    private static final String REQUEST = """
            {"model": "powerful", "messages": [{"role": "user", "content": "Capital of France?"}]}""";
    private static final String SAME_REQUEST_WRITTEN_DIFFERENTLY = """
            {"messages": [{"content": "Capital of France?",   "role": "user"}], "cache": true, "model": "powerful"}""";
    private static final String REQUEST_WITHOUT_CACHE = """
            {"model": "powerful", "cache": false, "messages": [{"role": "user", "content": "Capital of France?"}]}""";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private AccountRepository accounts;

    @Autowired
    private ApiKeyService keys;

    @Autowired
    private RequestLogRepository requestLog;

    @Autowired
    private StringRedisTemplate redis;

    private long teamId;
    private String apiKey;

    @DynamicPropertySource
    static void useStub(DynamicPropertyRegistry registry) {
        registry.add("gateway.openai.base-url", openAi::baseUrl);
        registry.add("gateway.openai.api-key", () -> "test-key");
    }

    @BeforeEach
    void setUp() {
        teamId = accounts.createTeam("cache-" + UUID.randomUUID()).id();
        apiKey = newKey(teamId);
        openAi.respond(200, StubOpenAi.SUCCESS, Map.of());
    }

    @AfterAll
    static void stopStub() {
        openAi.close();
    }

    @Test
    void answersARepeatedRequestWithoutCallingTheModel() {
        int before = openAi.requestCount();

        assertThat(post(REQUEST)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"cache": "miss", "content": "Paris", "usage": {"inputTokens": 12, "outputTokens": 3}}""");
        assertThat(post(SAME_REQUEST_WRITTEN_DIFFERENTLY)).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"model": "powerful", "provider": "openai", "providerModel": "gpt-6.3-astra", "content": "Paris",
                 "finishReason": "stop", "usage": {"inputTokens": 0, "outputTokens": 0}, "cache": "exact"}""");

        assertThat(openAi.requestCount() - before).isEqualTo(1);
        assertThat(requestLog.find(new Filter(teamId, null, null, null), 10))
                .extracting(LogEntry::cacheResult).containsExactly("EXACT", "MISS");
        assertThat(requestLog.find(new Filter(teamId, null, null, null), 1).getFirst().attempts()).isZero();
    }

    @Test
    void sharesAnswersWithinATeamOnly() {
        post(REQUEST);

        apiKey = newKey(teamId);
        assertThat(post(REQUEST)).bodyJson().extractingPath("$.cache").isEqualTo("exact");

        apiKey = newKey(accounts.createTeam("cache-" + UUID.randomUUID()).id());
        assertThat(post(REQUEST)).bodyJson().extractingPath("$.cache").isEqualTo("miss");
    }

    @Test
    void cacheCanBeBypassed() {
        assertThat(post(REQUEST_WITHOUT_CACHE)).bodyJson().extractingPath("$.cache").isEqualTo("bypass");
        // The first answer was not saved, and a saved one is not used.
        assertThat(post(REQUEST)).bodyJson().extractingPath("$.cache").isEqualTo("miss");
        assertThat(post(REQUEST_WITHOUT_CACHE)).bodyJson().extractingPath("$.cache").isEqualTo("bypass");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"finish_reason\": \"length\", \"message\": {\"content\": \"Par\"}}",
            "{\"finish_reason\": \"content_filter\", \"message\": {\"content\": \"Par\"}}",
            "{\"finish_reason\": \"stop\", \"message\": {\"content\": null, \"refusal\": \"No.\"}}",
            "{\"finish_reason\": \"stop\", \"message\": {\"content\": \"\"}}"})
    void doesNotKeepIncompleteAnswers(String choice) {
        openAi.respond(200, "{\"choices\": [" + choice
                + "], \"usage\": {\"prompt_tokens\": 1, \"completion_tokens\": 1}}", Map.of());
        assertThat(post(REQUEST)).hasStatusOk();

        assertThat(post(REQUEST)).bodyJson().extractingPath("$.cache").isEqualTo("miss");
    }

    @Test
    void doesNotKeepErrors() {
        openAi.respond(500, "{}", Map.of());
        assertThat(post(REQUEST)).hasStatus(502);
        openAi.respond(200, StubOpenAi.SUCCESS, Map.of());

        assertThat(post(REQUEST)).hasStatusOk().bodyJson().extractingPath("$.cache").isEqualTo("miss");
    }

    @Test
    void doesNotKeepAnswersOfAFallbackModel() {
        openAi.failModel("gpt-6.3-astra");
        assertThat(post(REQUEST)).bodyJson().extractingPath("$.model").isEqualTo("balanced");
        openAi.respond(200, StubOpenAi.SUCCESS, Map.of());

        assertThat(post(REQUEST)).bodyJson()
                .isLenientlyEqualTo("{\"model\": \"powerful\", \"cache\": \"miss\"}");
    }

    @Test
    void answersExpire() {
        post(REQUEST);

        Set<String> entries = redis.keys("cache:exact:" + teamId + ":*");
        assertThat(entries).hasSize(1);
        assertThat(redis.getExpire(entries.iterator().next())).isBetween(3500L, 3600L);
    }

    private String newKey(long team) {
        return keys.create(team, null, "test").secret();
    }

    private MvcTestResult post(String body) {
        return mvc.post().uri("/v1/chat").header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
