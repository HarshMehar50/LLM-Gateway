package org.example.llmgateway.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.example.llmgateway.auth.AccountRepository;
import org.example.llmgateway.auth.ApiKey;
import org.example.llmgateway.auth.ApiKeyService;
import org.example.llmgateway.auth.ApiKeyService.CreatedKey;
import org.example.llmgateway.auth.NotFoundException;
import org.example.llmgateway.auth.Team;
import org.example.llmgateway.dashboard.Stats;
import org.example.llmgateway.dashboard.StatsRepository;
import org.example.llmgateway.auth.User;
import org.example.llmgateway.requestlog.LogEntry;
import org.example.llmgateway.requestlog.RequestLogRepository;
import org.example.llmgateway.requestlog.RequestLogRepository.Filter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Manages teams, users and API keys, and reads the request log. Needs the admin key. */
@RestController
@RequestMapping("/admin")
public class AdminController {

    private static final int MAX_LOG_ENTRIES = 500;
    private static final int MAX_STATS_HOURS = 30 * 24;

    public record NewTeam(@NotBlank @Size(max = 100) String name) {
    }

    public record NewUser(@NotBlank @Size(max = 100) String name) {
    }

    /** @param userId leave out for a key that the whole team shares */
    public record NewKey(@NotBlank @Size(max = 100) String name, Long userId) {
    }

    /** A value that is left out goes back to the gateway's default. */
    public record NewLimit(@Min(1) @Max(1_000_000) Integer requestsPerMinute, @Min(1) @Max(1_000_000) Integer burst) {
    }

    private final AccountRepository accounts;
    private final ApiKeyService keys;
    private final RequestLogRepository requestLog;
    private final StatsRepository stats;

    public AdminController(AccountRepository accounts, ApiKeyService keys, RequestLogRepository requestLog,
                           StatsRepository stats) {
        this.accounts = accounts;
        this.keys = keys;
        this.requestLog = requestLog;
        this.stats = stats;
    }

    @PostMapping("/teams")
    @ResponseStatus(HttpStatus.CREATED)
    public Team createTeam(@Valid @RequestBody NewTeam team) {
        return accounts.createTeam(team.name());
    }

    @GetMapping("/teams")
    public List<Team> teams() {
        return accounts.findTeams();
    }

    @PostMapping("/teams/{teamId}/users")
    @ResponseStatus(HttpStatus.CREATED)
    public User createUser(@PathVariable long teamId, @Valid @RequestBody NewUser user) {
        requireTeam(teamId);
        return accounts.createUser(teamId, user.name());
    }

    @GetMapping("/teams/{teamId}/users")
    public List<User> users(@PathVariable long teamId) {
        requireTeam(teamId);
        return accounts.findUsers(teamId);
    }

    /** The response is the only place where the key itself is ever shown. */
    @PostMapping("/teams/{teamId}/keys")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedKey createKey(@PathVariable long teamId, @Valid @RequestBody NewKey key) {
        requireTeam(teamId);
        if (key.userId() != null && !accounts.userExists(teamId, key.userId())) {
            throw new NotFoundException("Team %d has no user %d".formatted(teamId, key.userId()));
        }
        return keys.create(teamId, key.userId(), key.name());
    }

    @GetMapping("/teams/{teamId}/keys")
    public List<ApiKey> keys(@PathVariable long teamId) {
        requireTeam(teamId);
        return accounts.findKeys(teamId);
    }

    @PutMapping("/keys/{keyId}/limit")
    public ApiKey setLimit(@PathVariable long keyId, @Valid @RequestBody NewLimit limit) {
        return accounts.updateLimit(keyId, limit.requestsPerMinute(), limit.burst())
                .orElseThrow(() -> new NotFoundException("There is no key " + keyId));
    }

    @DeleteMapping("/keys/{keyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeKey(@PathVariable long keyId) {
        if (!accounts.revokeKey(keyId)) {
            throw new NotFoundException("There is no key " + keyId);
        }
    }

    /** @param day in UTC, such as 2026-12-15 */
    @GetMapping("/requests")
    public List<LogEntry> requests(@RequestParam(required = false) Long teamId,
                                   @RequestParam(required = false) Long userId,
                                   @RequestParam(required = false) Long keyId,
                                   @RequestParam(required = false) LocalDate day,
                                   @RequestParam(defaultValue = "100") int limit) {
        return requestLog.find(new Filter(teamId, userId, keyId, day), Math.clamp(limit, 1, MAX_LOG_ENTRIES));
    }

    /** Figures for the dashboard over the last {@code hours}, at most 30 days, for one team or all. */
    @GetMapping("/stats")
    public Stats stats(@RequestParam(defaultValue = "24") int hours, @RequestParam(required = false) Long teamId) {
        return stats.stats(Math.clamp(hours, 1, MAX_STATS_HOURS), teamId);
    }

    private void requireTeam(long teamId) {
        if (!accounts.teamExists(teamId)) {
            throw new NotFoundException("There is no team " + teamId);
        }
    }
}
