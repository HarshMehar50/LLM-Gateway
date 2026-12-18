package org.example.llmgateway.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Map;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

// Short waits, and circuits that never open so that tests don't affect each other.
@SpringBootTest(properties = {
        "gateway.resilience.initial-backoff=1ms",
        "gateway.resilience.max-backoff=10ms",
        "gateway.resilience.circuit-failure-threshold=1000"})
@AutoConfigureMockMvc
@Import(TestInfrastructure.class)
class ChatApiTest {

    private static final StubOpenAi openAi = new StubOpenAi();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private RequestLogRepository requestLog;

    private long teamId;
    private String apiKey;

    @DynamicPropertySource
    static void useStub(DynamicPropertyRegistry registry) {
        registry.add("gateway.openai.base-url", openAi::baseUrl);
        registry.add("gateway.openai.api-key", () -> "test-key");
    }

    @BeforeEach
    void createKey(@Autowired AccountRepository accounts, @Autowired ApiKeyService keys) {
        teamId = accounts.createTeam("chat-" + UUID.randomUUID()).id();
        apiKey = keys.create(teamId, null, "test").secret();
    }

    @BeforeEach
    void resetStub() {
        openAi.respond(200, StubOpenAi.SUCCESS, Map.of());
    }

    @AfterAll
    static void stopStub() {
        openAi.close();
    }

    @Test
    void changingOnlyTheModelSwitchesProvider() {
        String request = """
                {"model": "%s", "messages": [{"role": "user", "content": "Capital of France?"}]}""";

        assertThat(post(request.formatted("mock"))).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"model": "mock", "provider": "mock", "providerModel": "mock-1",
                 "content": "Mock reply to: Capital of France?", "finishReason": "stop",
                 "usage": {"inputTokens": 3, "outputTokens": 6}, "cache": "miss"}""");
        assertThat(post(request.formatted("fast"))).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"model": "fast", "provider": "openai", "providerModel": "gpt-6-luna",
                 "content": "Paris", "finishReason": "stop", "usage": {"inputTokens": 12, "outputTokens": 3},
                 "cache": "miss"}""");
    }

    @Test
    void autoChoosesTheModelByDifficulty() {
        String request = """
                {"model": "%s", "messages": [{"role": "user", "content": "%s"}]}""";
        String easy = "Capital of France?";

        assertThat(post(request.formatted("auto", easy))).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("{\"model\": \"fast\", \"cache\": \"miss\"}");
        assertThat(post(request.formatted("auto", "Prove that the square root of 2 is irrational"))).bodyJson()
                .extractingPath("$.model").isEqualTo("powerful");
        // Routing comes before the cache, so it finds the answer whichever way the model was chosen.
        assertThat(post(request.formatted("fast", easy))).bodyJson().extractingPath("$.cache").isEqualTo("exact");

        assertThat(requestLog.find(new Filter(teamId, null, null, null), 10))
                .extracting(LogEntry::requestedModel, LogEntry::routing)
                .containsExactly(tuple("fast", null), tuple("auto", "powerful: reasoning"),
                        tuple("auto", "fast: nothing hard found"));
    }

    @Test
    void fallsBackToTheNextModel() {
        openAi.failModel("gpt-6.3-astra");

        assertThat(post("""
                {"model": "powerful", "messages": [{"role": "user", "content": "hi"}]}"""))
                .hasStatusOk().bodyJson().isLenientlyEqualTo("""
                        {"model": "balanced", "provider": "openai", "providerModel": "gpt-6.2-sol"}""");
    }

    @Test
    void fallbackCanBeTriedWithTheMockAlone() {
        assertThat(post("""
                {"model": "mock-failing", "messages": [{"role": "user", "content": "hi"}]}"""))
                .hasStatusOk().bodyJson().isLenientlyEqualTo("""
                        {"model": "mock", "content": "Mock reply to: hi"}""");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', textBlock = """
            {"model": "nope", "messages": [{"role": "user", "content": "hi"}]}      | Unknown model 'nope'. Available models: balanced, fast, mock, mock-failing, powerful
            {"model": "mock", "messages": []}                                       | messages must not be empty
            {"messages": [{"role": "user", "content": "hi"}]}                       | model must not be blank
            {"model": "mock", "messages": [{"role": "user", "content": " "}]}       | messages[0].content must not be blank
            {"model": "mock", "messages": [{"role": "assistant", "content": "hi"}]} | the last message must have the role 'user'
            {"model": "mock", "messages": [{"role": "robot", "content": "hi"}]}     | Invalid value 'robot' for field 'role'
            {"model": "mock", "stream": true, "messages": [{"role": "user", "content": "hi"}]} | Unknown field 'stream'
            {"model": "mock", "maxTokens": 0, "messages": [{"role": "user", "content": "hi"}]} | maxTokens must be greater than 0
            {oops                                                                   | The request body is not valid JSON for this endpoint
            """)
    void explainsInvalidRequests(String body, String detail) {
        assertThat(post(body)).hasStatus(400).bodyJson().extractingPath("$.detail").isEqualTo(detail);
    }

    @ParameterizedTest
    @CsvSource({"400, 400", "401, 502", "408, 504", "429, 503", "500, 502"})
    void mapsProviderFailures(int providerStatus, int gatewayStatus) {
        openAi.respond(providerStatus, "{\"error\": {\"message\": \"details\"}}", Map.of());

        assertThat(post("""
                {"model": "fast", "messages": [{"role": "user", "content": "hi"}]}""")).hasStatus(gatewayStatus);
    }

    @Test
    void passesOnRetryAfter() {
        openAi.respond(429, "{}", Map.of("Retry-After", "7"));

        assertThat(post("""
                {"model": "fast", "messages": [{"role": "user", "content": "hi"}]}"""))
                .hasStatus(503).hasHeader("Retry-After", "7");
    }

    private MvcTestResult post(String body) {
        return mvc.post().uri("/v1/chat").header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }
}
