package org.example.llmgateway.resilience;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.example.llmgateway.provider.ChatProvider;
import org.example.llmgateway.provider.FinishReason;
import org.example.llmgateway.provider.GatewayProperties;
import org.example.llmgateway.provider.GatewayProperties.Model;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ModelCatalog;
import org.example.llmgateway.provider.ProviderException;
import org.example.llmgateway.provider.ProviderException.Kind;
import org.example.llmgateway.provider.ProviderRequest;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.provider.Role;
import org.example.llmgateway.provider.Usage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Runs on a fake clock that only moves when the service sleeps or a scripted call takes time. */
class ResilientChatServiceTest {

    private static final ResilienceProperties PROPERTIES = new ResilienceProperties(3, Duration.ofSeconds(1),
            Duration.ofSeconds(10), Duration.ofSeconds(100), 4, Duration.ofSeconds(30));

    private Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final List<Duration> sleeps = new ArrayList<>();
    private final ScriptedProvider provider = new ScriptedProvider();
    private final ResilientChatService service = new ResilientChatService(
            new ModelCatalog(new GatewayProperties(Map.of(
                    "main", new Model("scripted", "main", List.of("second", "third")),
                    "second", new Model("scripted", "second", List.of()),
                    "third", new Model("scripted", "third", List.of()))), List.of(provider)),
            PROPERTIES, () -> now, duration -> {
                sleeps.add(duration);
                now = now.plus(duration);
            });

    @ParameterizedTest
    @EnumSource(value = Kind.class, names = {"TIMEOUT", "RATE_LIMITED", "UNAVAILABLE"})
    void retriesTemporaryFailures(Kind kind) {
        provider.fail("main", kind);

        assertThat(answeringModel()).isEqualTo("main");
        assertThat(provider.calls).containsExactly("main", "main");
    }

    @ParameterizedTest
    @EnumSource(value = Kind.class, names = {"INVALID_REQUEST", "MISCONFIGURED"})
    void neitherRetriesNorFallsBackOnPermanentFailures(Kind kind) {
        provider.fail("main", kind);

        assertThat(failure().kind()).isEqualTo(kind);
        assertThat(provider.calls).containsExactly("main");
        assertThat(sleeps).isEmpty();
    }

    @Test
    void backsOffLongerEachTimeWithJitter() {
        provider.fail("main", Kind.UNAVAILABLE, Kind.UNAVAILABLE);

        answeringModel();

        assertThat(sleeps).hasSize(2);
        assertThat(sleeps.get(0)).isBetween(Duration.ofMillis(500), Duration.ofMillis(1000));
        assertThat(sleeps.get(1)).isBetween(Duration.ofMillis(1000), Duration.ofMillis(2000));
    }

    @Test
    void waitsAsLongAsTheProviderAsks() {
        provider.fail("main", rateLimited(Duration.ofSeconds(7)));

        assertThat(answeringModel()).isEqualTo("main");
        assertThat(sleeps).containsExactly(Duration.ofSeconds(7));
    }

    @Test
    void fallsBackAtOnceWhenTheProviderAsksForTooLongAWait() {
        provider.fail("main", rateLimited(Duration.ofSeconds(60)));

        assertThat(answeringModel()).isEqualTo("second");
        assertThat(sleeps).isEmpty();
    }

    @Test
    void worksThroughFallbacksInOrder() {
        provider.alwaysFail("main", Kind.UNAVAILABLE);
        provider.alwaysFail("second", Kind.TIMEOUT);

        assertThat(answeringModel()).isEqualTo("third");
        assertThat(provider.calls).containsExactly("main", "main", "main", "second", "second", "second", "third");
    }

    @Test
    void reportsTheRequestedModelsErrorWhenEverythingFails() {
        provider.alwaysFail("main", Kind.RATE_LIMITED);
        provider.alwaysFail("second", Kind.INVALID_REQUEST);
        provider.alwaysFail("third", Kind.UNAVAILABLE);

        assertThat(failure().kind()).isEqualTo(Kind.RATE_LIMITED);
        assertThat(provider.calls).containsExactly("main", "main", "main", "second", "third", "third", "third");
    }

    @Test
    void countsAttemptsOverAllModels() {
        provider.alwaysFail("main", Kind.UNAVAILABLE);
        assertThat(service.chat("main", messages(), null).attempts()).isEqualTo(4);

        provider.alwaysFail("second", Kind.INVALID_REQUEST);
        provider.alwaysFail("third", Kind.INVALID_REQUEST);
        // One more on main, which opens its circuit, and one on each fallback.
        assertThat(catchThrowableOfType(ChatFailedException.class, () -> service.chat("main", messages(), null))
                .attempts()).isEqualTo(3);
    }

    @Test
    void staysWithinTheDeadline() {
        provider.alwaysFail("main", Kind.TIMEOUT);
        provider.callDuration = Duration.ofSeconds(60);

        assertThat(failure().kind()).isEqualTo(Kind.TIMEOUT);
        // The second attempt only gets what is left, and then there is no time for a fallback.
        assertThat(provider.calls).containsExactly("main", "main");
        assertThat(provider.timeouts.get(0)).isEqualTo(Duration.ofSeconds(100));
        assertThat(provider.timeouts.get(1)).isLessThan(Duration.ofSeconds(40));
    }

    @Test
    void skipsAModelThatKeepsFailingAndTriesItAgainLater() {
        provider.alwaysFail("main", Kind.UNAVAILABLE);
        answeringModel(); // 3 failures
        answeringModel(); // the 4th opens the circuit, so there are no more retries
        assertThat(provider.calls).containsExactly("main", "main", "main", "second", "main", "second");

        provider.calls.clear();
        assertThat(answeringModel()).isEqualTo("second");
        assertThat(provider.calls).containsExactly("second");

        now = now.plusSeconds(30);
        provider.recover("main");
        assertThat(answeringModel()).isEqualTo("main");
    }

    @Test
    void saysWhenToComeBackIfEveryModelIsPaused() {
        for (String model : List.of("main", "second", "third")) {
            provider.alwaysFail(model, Kind.UNAVAILABLE);
        }
        failure();
        failure();
        provider.calls.clear();

        ProviderException failure = failure();

        assertThat(provider.calls).isEmpty();
        assertThat(failure).hasMessage("Model 'main' is paused after repeated failures");
        assertThat(failure.retryAfter()).hasValueSatisfying(
                wait -> assertThat(wait).isBetween(Duration.ofSeconds(1), Duration.ofSeconds(30)));
    }

    @Test
    void stopsWhenInterrupted() {
        var interrupted = new ResilientChatService(
                new ModelCatalog(new GatewayProperties(Map.of("main", new Model("scripted", "main", List.of()))),
                        List.of(provider)),
                PROPERTIES, () -> now, duration -> {
                    throw new InterruptedException();
                });
        provider.alwaysFail("main", Kind.UNAVAILABLE);

        assertThatThrownBy(() -> interrupted.chat("main", messages(), null)).isInstanceOf(ChatFailedException.class);
        assertThat(Thread.interrupted()).isTrue();
        assertThat(provider.calls).hasSize(1);
    }

    private String answeringModel() {
        return service.chat("main", messages(), null).target().name();
    }

    private ProviderException failure() {
        return catchThrowableOfType(ChatFailedException.class, () -> service.chat("main", messages(), null)).failure();
    }

    private static List<Message> messages() {
        return List.of(new Message(Role.USER, "hi"));
    }

    private static ProviderException rateLimited(Duration retryAfter) {
        return new ProviderException(Kind.RATE_LIMITED, "slow down", retryAfter, null);
    }

    private class ScriptedProvider implements ChatProvider {

        private final Map<String, Deque<ProviderException>> failures = new HashMap<>();
        private final Map<String, Kind> permanent = new HashMap<>();
        private final List<String> calls = new ArrayList<>();
        private final List<Duration> timeouts = new ArrayList<>();
        private Duration callDuration = Duration.ZERO;

        void fail(String model, Kind... kinds) {
            fail(model, Arrays.stream(kinds).map(kind -> new ProviderException(kind, "scripted"))
                    .toArray(ProviderException[]::new));
        }

        void fail(String model, ProviderException... exceptions) {
            failures.put(model, new ArrayDeque<>(List.of(exceptions)));
        }

        void alwaysFail(String model, Kind kind) {
            permanent.put(model, kind);
        }

        void recover(String model) {
            permanent.remove(model);
        }

        @Override
        public String name() {
            return "scripted";
        }

        @Override
        public ProviderResponse chat(ProviderRequest request) {
            calls.add(request.model());
            timeouts.add(request.timeout());
            now = now.plus(callDuration.compareTo(request.timeout()) < 0 ? callDuration : request.timeout());
            if (permanent.containsKey(request.model())) {
                throw new ProviderException(permanent.get(request.model()), "scripted");
            }
            Deque<ProviderException> scripted = failures.get(request.model());
            if (scripted != null && !scripted.isEmpty()) {
                throw scripted.poll();
            }
            return new ProviderResponse("ok", FinishReason.STOP, new Usage(1, 1));
        }
    }
}
