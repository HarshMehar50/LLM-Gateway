package org.example.llmgateway.provider.openai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.example.llmgateway.StubOpenAi;
import org.example.llmgateway.provider.FinishReason;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ProviderException;
import org.example.llmgateway.provider.ProviderException.Kind;
import org.example.llmgateway.provider.ProviderRequest;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.provider.Role;
import org.example.llmgateway.provider.Usage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.springframework.web.client.RestClient;

class OpenAiProviderTest {

    private static final ProviderRequest REQUEST = new ProviderRequest("gpt-test",
            List.of(new Message(Role.SYSTEM, "Be brief."), new Message(Role.USER, "Capital of France?")), 50,
            Duration.ofMinutes(1));

    private final StubOpenAi openAi = new StubOpenAi();

    @AfterEach
    void stopServer() {
        openAi.close();
    }

    @Test
    void translatesRequestAndResponse() throws Exception {
        ProviderResponse response = provider("test-key").chat(REQUEST);

        assertThat(response).isEqualTo(new ProviderResponse("Paris", FinishReason.STOP, new Usage(12, 3)));
        assertThat(openAi.lastAuthorization()).isEqualTo("Bearer test-key");
        JSONAssert.assertEquals("""
                {"model": "gpt-test", "max_completion_tokens": 50, "messages": [
                  {"role": "developer", "content": "Be brief."},
                  {"role": "user", "content": "Capital of France?"}]}""", openAi.lastBody(), true);
    }

    @Test
    void leavesOutTokenLimitWhenNotSet() {
        provider("test-key").chat(new ProviderRequest("gpt-test", REQUEST.messages(), null, REQUEST.timeout()));

        assertThat(openAi.lastBody()).doesNotContain("max_completion_tokens");
    }

    @Test
    void reportsRefusals() {
        openAi.respond(200, """
                {"choices": [{"finish_reason": "stop", "message": {"content": null, "refusal": "I can't help."}}],
                 "usage": {"prompt_tokens": 1, "completion_tokens": 2}}""", Map.of());

        ProviderResponse response = provider("test-key").chat(REQUEST);

        assertThat(response.finishReason()).isEqualTo(FinishReason.REFUSAL);
        assertThat(response.content()).isEqualTo("I can't help.");
    }

    @Test
    void returnsEmptyContentWhenLimitIsSpentOnReasoning() {
        openAi.respond(200, """
                {"choices": [{"finish_reason": "length", "message": {"content": null}}],
                 "usage": {"prompt_tokens": 1, "completion_tokens": 50}}""", Map.of());

        ProviderResponse response = provider("test-key").chat(REQUEST);

        assertThat(response.finishReason()).isEqualTo(FinishReason.LENGTH);
        assertThat(response.content()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "400, invalid_value,       INVALID_REQUEST, false",
            "401, invalid_api_key,     MISCONFIGURED,   false",
            "404, model_not_found,     MISCONFIGURED,   false",
            "408, timeout,             TIMEOUT,         true",
            "429, rate_limit_exceeded, RATE_LIMITED,    true",
            "429, insufficient_quota,  MISCONFIGURED,   false",
            "500, server_error,        UNAVAILABLE,     true",
            "503, overloaded,          UNAVAILABLE,     true"})
    void classifiesErrors(int status, String code, Kind kind, boolean retryable) {
        openAi.respond(status, """
                {"error": {"message": "details", "type": "t", "param": null, "code": "%s"}}""".formatted(code), Map.of());

        ProviderException e = callAndCatch(provider("test-key"));

        assertThat(e.kind()).isEqualTo(kind);
        assertThat(e.isRetryable()).isEqualTo(retryable);
    }

    @Test
    void readsRetryAfter() {
        openAi.respond(429, "{}", Map.of("Retry-After", "7"));

        assertThat(callAndCatch(provider("test-key")).retryAfter()).contains(Duration.ofSeconds(7));
    }

    @Test
    void doesNotRepeatAuthenticationErrorDetails() {
        openAi.respond(401, """
                {"error": {"message": "Incorrect API key provided: sk-ab***yz", "code": "invalid_api_key"}}""", Map.of());

        assertThat(callAndCatch(provider("test-key"))).hasMessageNotContaining("sk-");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"502 | <html>Bad gateway</html>", "200 | not json", "200 | {}"})
    void treatsUnreadableResponsesAsUnavailable(int status, String body) {
        openAi.respond(status, body, Map.of());

        assertThat(callAndCatch(provider("test-key")).kind()).isEqualTo(Kind.UNAVAILABLE);
    }

    @Test
    void reportsTimeouts() {
        openAi.delay(Duration.ofSeconds(3));

        assertThat(callAndCatch(provider("test-key")).kind()).isEqualTo(Kind.TIMEOUT);
    }

    @Test
    void stopsWhenTheRequestsOwnTimeoutIsShorter() {
        openAi.delay(Duration.ofMillis(800));
        ProviderRequest hurried = new ProviderRequest("gpt-test", REQUEST.messages(), null, Duration.ofMillis(200));

        assertThat(catchThrowableOfType(ProviderException.class, () -> provider("test-key").chat(hurried)).kind())
                .isEqualTo(Kind.TIMEOUT);
    }

    @Test
    void reportsConnectionFailures() {
        OpenAiProvider provider = provider("test-key");
        openAi.close();

        assertThat(callAndCatch(provider).kind()).isEqualTo(Kind.UNAVAILABLE);
    }

    @Test
    void failsWithoutCallingWhenKeyIsMissing() {
        assertThat(callAndCatch(provider("")).kind()).isEqualTo(Kind.MISCONFIGURED);
        assertThat(openAi.lastBody()).isNull();
    }

    private OpenAiProvider provider(String apiKey) {
        return new OpenAiProvider(
                new OpenAiProperties(openAi.baseUrl(), apiKey, Duration.ofSeconds(1), Duration.ofSeconds(1)),
                RestClient.builder());
    }

    private static ProviderException callAndCatch(OpenAiProvider provider) {
        return catchThrowableOfType(ProviderException.class, () -> provider.chat(REQUEST));
    }
}
