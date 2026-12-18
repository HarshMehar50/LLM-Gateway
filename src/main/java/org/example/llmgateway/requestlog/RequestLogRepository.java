package org.example.llmgateway.requestlog;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RequestLogRepository {

    /** Every field narrows the result; null means any. The day is in UTC. */
    public record Filter(Long teamId, Long userId, Long keyId, LocalDate day) {
    }

    private final JdbcClient jdbc;

    public RequestLogRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void save(long keyId, RequestTrace trace, int status) {
        jdbc.sql("""
                        insert into request_log (api_key_id, requested_model, answered_model, provider, provider_model,
                            finish_reason, input_tokens, output_tokens, attempts, status, error, latency_ms,
                            cache_result, routing)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(keyId, trace.requestedModel, trace.answeredModel, trace.provider, trace.providerModel,
                        trace.finishReason, trace.inputTokens, trace.outputTokens, trace.attempts, status, trace.error,
                        trace.elapsedMillis(), trace.cacheResult, trace.routing)
                .update();
    }

    /** Newest first. */
    public List<LogEntry> find(Filter filter, int limit) {
        StringBuilder sql = new StringBuilder("""
                select log.*, api_key.team_id, api_key.user_id
                from request_log log join api_key on api_key.id = log.api_key_id
                where true""");
        var params = new ArrayList<Object>();
        if (filter.teamId() != null) {
            sql.append(" and api_key.team_id = ?");
            params.add(filter.teamId());
        }
        if (filter.userId() != null) {
            sql.append(" and api_key.user_id = ?");
            params.add(filter.userId());
        }
        if (filter.keyId() != null) {
            sql.append(" and log.api_key_id = ?");
            params.add(filter.keyId());
        }
        if (filter.day() != null) {
            OffsetDateTime start = filter.day().atStartOfDay().atOffset(ZoneOffset.UTC);
            sql.append(" and log.created_at >= ? and log.created_at < ?");
            params.add(start);
            params.add(start.plusDays(1));
        }
        sql.append(" order by log.id desc limit ?");
        params.add(limit);
        return jdbc.sql(sql.toString()).params(params).query(LogEntry.class).list();
    }
}
