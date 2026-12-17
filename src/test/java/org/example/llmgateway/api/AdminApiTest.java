package org.example.llmgateway.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.example.llmgateway.TestInfrastructure;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Uses only the mock provider. Every test works in a team of its own. */
@SpringBootTest(properties = {
        "gateway.admin.key=admin-secret",
        "gateway.resilience.initial-backoff=1ms",
        "gateway.resilience.circuit-failure-threshold=1000"})
@AutoConfigureMockMvc
@Import(TestInfrastructure.class)
class AdminApiTest {

    private static final String CHAT = """
            {"model": "%s", "messages": [{"role": "user", "content": "a private question"}]}""";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    private String teamName;
    private int teamId;

    @BeforeEach
    void createTeam() {
        teamName = "team-" + UUID.randomUUID();
        teamId = read(admin("POST", "/admin/teams", "{\"name\": \"" + teamName + "\"}"), "$.id");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bearer wrong", "Bearer ", "admin-secret", ""})
    void needsTheAdminKey(String authorization) {
        assertThat(send("GET", "/admin/teams", authorization, null))
                .hasStatus(401).hasHeader("WWW-Authenticate", "Bearer");
    }

    @Test
    void apiKeysDoNotOpenTheAdminApi() {
        String secret = read(createKey("{\"name\": \"app\"}"), "$.secret");

        assertThat(send("GET", "/admin/teams", "Bearer " + secret, null)).hasStatus(401);
    }

    @Test
    void theAdminKeyDoesNotOpenTheChatApi() {
        assertThat(chat("admin-secret", "mock")).hasStatus(401);
    }

    @Test
    void createdKeyWorksUntilRevoked() {
        MvcTestResult created = createKey("{\"name\": \"app\"}");
        assertThat(created).hasStatus(201);
        String secret = read(created, "$.secret");
        int keyId = read(created, "$.details.id");

        assertThat(chat(secret, "mock")).hasStatusOk();
        assertThat(admin("DELETE", "/admin/keys/" + keyId, null)).hasStatus(204);
        assertThat(chat(secret, "mock")).hasStatus(401);
    }

    @Test
    void keyIsShownOnceAndOnlyItsHashIsStored() {
        String secret = read(createKey("{\"name\": \"app\"}"), "$.secret");

        assertThat(secret).startsWith("gw_").hasSize(46);
        assertThat(admin("GET", "/admin/teams/" + teamId + "/keys", null)).bodyText()
                .contains(secret.substring(0, 8)).doesNotContain(secret).doesNotContainIgnoringCase("hash");
        assertThat(jdbc.sql("select api_key::text from api_key where team_id = ?").param(teamId)
                .query(String.class).single()).doesNotContain(secret);
    }

    @Test
    void rejectsDuplicatesAndUnknownIds() {
        assertThat(admin("POST", "/admin/teams", "{\"name\": \"" + teamName + "\"}")).hasStatus(409);
        assertThat(admin("POST", "/admin/teams", "{\"name\": \" \"}")).hasStatus(400);
        assertThat(admin("POST", "/admin/teams/999999/users", "{\"name\": \"ann\"}")).hasStatus(404);
        assertThat(admin("GET", "/admin/teams/999999/keys", null)).hasStatus(404);
        assertThat(admin("DELETE", "/admin/keys/999999", null)).hasStatus(404);
    }

    @Test
    void aKeyCannotBelongToAnotherTeamsUser() {
        int otherTeam = read(admin("POST", "/admin/teams", "{\"name\": \"other-" + UUID.randomUUID() + "\"}"), "$.id");
        int stranger = read(admin("POST", "/admin/teams/" + otherTeam + "/users", "{\"name\": \"ann\"}"), "$.id");

        assertThat(createKey("{\"name\": \"app\", \"userId\": " + stranger + "}")).hasStatus(404);
    }

    @Test
    void logsAnswersFailuresAndInvalidRequests() {
        String secret = read(createKey("{\"name\": \"app\"}"), "$.secret");
        chat(secret, "mock-failing");
        chat(secret, "nope");
        send("POST", "/v1/chat", "Bearer " + secret, "{oops");

        MvcTestResult log = admin("GET", "/admin/requests?teamId=" + teamId, null);

        assertThat(log).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                [{"requestedModel": null, "attempts": 0, "status": 400},
                 {"requestedModel": "nope", "answeredModel": null, "attempts": 0, "status": 400},
                 {"requestedModel": "mock-failing", "answeredModel": "mock", "provider": "mock",
                  "providerModel": "mock-1", "finishReason": "STOP", "inputTokens": 3, "outputTokens": 6,
                  "attempts": 3, "status": 200, "error": null}]""");
        assertThat(log).bodyText().doesNotContain("private question");
    }

    @Test
    void keysCanHaveTheirOwnRateLimit() {
        MvcTestResult created = createKey("{\"name\": \"app\"}");
        String secret = read(created, "$.secret");
        String limitUri = "/admin/keys/" + read(created, "$.details.id") + "/limit";
        assertThat(admin("PUT", limitUri, "{\"requestsPerMinute\": 2, \"burst\": 1}")).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("{\"requestsPerMinute\": 2, \"burst\": 1}");

        assertThat(chat(secret, "mock")).hasStatusOk();
        MvcTestResult limited = chat(secret, "mock");
        assertThat(limited).hasStatus(429).bodyJson().extractingPath("$.detail")
                .isEqualTo("This API key is over its limit of 2 requests per minute");
        assertThat(Integer.parseInt(limited.getResponse().getHeader("Retry-After"))).isBetween(1, 30);
        assertThat(admin("GET", "/admin/requests?teamId=" + teamId + "&limit=1", null)).bodyJson()
                .isLenientlyEqualTo("[{\"status\": 429, \"attempts\": 0}]");

        assertThat(admin("PUT", limitUri, "{}")).hasStatusOk().bodyJson()
                .isLenientlyEqualTo("{\"requestsPerMinute\": null, \"burst\": null}");
        assertThat(admin("PUT", limitUri, "{\"burst\": 0}")).hasStatus(400);
        assertThat(admin("PUT", "/admin/keys/999999/limit", "{}")).hasStatus(404);
    }

    @Test
    void doesNotLogUnauthenticatedRequests() {
        long before = jdbc.sql("select count(*) from request_log").query(Long.class).single();

        assertThat(chat("gw_wrong", "mock")).hasStatus(401);

        assertThat(jdbc.sql("select count(*) from request_log").query(Long.class).single()).isEqualTo(before);
    }

    @Test
    void filtersTheLogByKeyUserAndDay() {
        int userId = read(admin("POST", "/admin/teams/" + teamId + "/users", "{\"name\": \"ann\"}"), "$.id");
        MvcTestResult shared = createKey("{\"name\": \"shared\"}");
        MvcTestResult personal = createKey("{\"name\": \"personal\", \"userId\": " + userId + "}");
        int sharedId = read(shared, "$.details.id");
        int personalId = read(personal, "$.details.id");
        chat(read(shared, "$.secret"), "mock");
        chat(read(personal, "$.secret"), "mock");
        jdbc.sql("update request_log set created_at = '2026-01-31T23:59:59Z' where api_key_id = ?")
                .param(sharedId).update();

        assertThat(loggedKeys("")).containsExactly(personalId, sharedId);
        assertThat(loggedKeys("&userId=" + userId)).containsExactly(personalId);
        assertThat(loggedKeys("&keyId=" + sharedId)).containsExactly(sharedId);
        assertThat(loggedKeys("&day=2026-01-31")).containsExactly(sharedId);
        assertThat(loggedKeys("&day=2026-02-01")).isEmpty();
        assertThat(loggedKeys("&day=" + LocalDate.now(ZoneOffset.UTC))).containsExactly(personalId);
        assertThat(loggedKeys("&limit=1")).containsExactly(personalId);
    }

    private List<Integer> loggedKeys(String filter) {
        return read(admin("GET", "/admin/requests?teamId=" + teamId + filter, null), "$[*].apiKeyId");
    }

    private MvcTestResult createKey(String body) {
        return admin("POST", "/admin/teams/" + teamId + "/keys", body);
    }

    private MvcTestResult chat(String secret, String model) {
        return send("POST", "/v1/chat", "Bearer " + secret, CHAT.formatted(model));
    }

    private MvcTestResult admin(String method, String uri, String body) {
        return send(method, uri, "Bearer admin-secret", body);
    }

    private MvcTestResult send(String method, String uri, String authorization, String body) {
        var request = mvc.method(HttpMethod.valueOf(method)).uri(uri).header("Authorization", authorization);
        return body == null ? request.exchange()
                : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private static <T> T read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
