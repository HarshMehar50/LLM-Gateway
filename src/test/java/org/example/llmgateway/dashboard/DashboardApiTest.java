package org.example.llmgateway.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.example.llmgateway.TestInfrastructure;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Uses only the mock provider. Every test works in a team of its own, so other tests' requests don't count. */
@SpringBootTest(properties = {
        "gateway.admin.key=admin-secret",
        "gateway.resilience.initial-backoff=1ms",
        "gateway.resilience.circuit-failure-threshold=1000"})
@AutoConfigureMockMvc
@Import(TestInfrastructure.class)
class DashboardApiTest {

    private static final String CHAT = """
            {"model": "%s", "messages": [{"role": "user", "content": "hello %s"}]}""";

    @Autowired
    private MockMvcTester mvc;

    private String teamName;
    private int teamId;
    private String apiKey;

    @BeforeEach
    void createTeamAndKey() {
        teamName = "team-" + UUID.randomUUID();
        teamId = read(admin("POST", "/admin/teams", "{\"name\": \"" + teamName + "\"}"), "$.id");
        apiKey = read(admin("POST", "/admin/teams/" + teamId + "/keys", "{\"name\": \"app\"}"), "$.secret");
    }

    @Test
    void countsWhatHappenedToEachRequest() {
        chat("mock", "a");                // answered by a model
        chat("mock", "a");                // the same again, from the cache
        chat("mock-failing", "b");        // answered after a fallback
        chat("no-such-model", "c");       // rejected

        MvcTestResult stats = admin("GET", "/admin/stats?hours=1&teamId=" + teamId, null);

        assertThat(stats).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"summary": {"requests": 4, "answered": 2, "cached": 1, "rejected": 1, "rateLimited": 0,
                             "failed": 0, "retried": 1}}""");
        assertThat((Integer) read(stats, "$.summary.inputTokens")).isPositive();
        assertThat((Integer) read(stats, "$.summary.p95LatencyMs")).isNotNull();
        assertThat(this.<List<Integer>>read(stats, "$.buckets[*].answered").stream().mapToInt(i -> i).sum()).isEqualTo(2);
        assertThat(this.<List<Integer>>read(stats, "$.buckets[*].cached").stream().mapToInt(i -> i).sum()).isEqualTo(1);
        assertThat(this.<List<String>>read(stats, "$.models[*].model")).containsExactly("mock");
        assertThat(this.<List<String>>read(stats, "$.teams[*].team")).containsExactly(teamName);
        assertThat(this.<List<Integer>>read(stats, "$.teams[*].requests")).containsExactly(4);
    }

    @Test
    void anEmptyPeriodHasZerosAndNoTimes() {
        MvcTestResult stats = admin("GET", "/admin/stats?hours=24&teamId=" + teamId, null);

        assertThat(stats).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("""
                        {"bucketMinutes": 60, "models": [], "teams": [],
                         "summary": {"requests": 0, "answered": 0, "p50LatencyMs": null, "p95LatencyMs": null}}""");
        // One bucket for each hour, so the chart shows quiet hours as zero instead of skipping them.
        assertThat(this.<List<Object>>read(stats, "$.buckets")).hasSizeBetween(24, 25);
    }

    @Test
    void keepsTheWindowBetweenAnHourAndThirtyDays() {
        assertThat(window("hours=0")).isEqualTo(Duration.ofHours(1));
        assertThat(window("hours=100000")).isEqualTo(Duration.ofDays(30));
        assertThat(window("")).isEqualTo(Duration.ofHours(24));
    }

    @Test
    void figuresNeedTheAdminKey() {
        assertThat(mvc.get().uri("/admin/stats")).hasStatus(401);
        assertThat(mvc.get().uri("/admin/stats").header("Authorization", "Bearer " + apiKey)).hasStatus(401);
    }

    @Test
    void thePageItselfOpensWithoutAKey() {
        assertThat(mvc.get().uri("/")).hasStatus3xxRedirection().hasRedirectedUrl("/dashboard.html");
        assertThat(mvc.get().uri("/dashboard.html")).hasStatusOk()
                .hasContentTypeCompatibleWith(MediaType.TEXT_HTML).bodyText().contains("<title>LLM Gateway dashboard");
    }

    private Duration window(String query) {
        MvcTestResult stats = admin("GET", "/admin/stats?teamId=" + teamId + "&" + query, null);
        return Duration.between(OffsetDateTime.parse(read(stats, "$.from")), OffsetDateTime.parse(read(stats, "$.to")));
    }

    private void chat(String model, String text) {
        mvc.post().uri("/v1/chat").header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON).content(CHAT.formatted(model, text)).exchange();
    }

    private MvcTestResult admin(String method, String uri, String body) {
        var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method)).uri(uri)
                .header("Authorization", "Bearer admin-secret");
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return request.exchange();
    }

    private <T> T read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
