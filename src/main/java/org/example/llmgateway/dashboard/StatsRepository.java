package org.example.llmgateway.dashboard;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.example.llmgateway.dashboard.Stats.Bucket;
import org.example.llmgateway.dashboard.Stats.ModelRow;
import org.example.llmgateway.dashboard.Stats.Summary;
import org.example.llmgateway.dashboard.Stats.TeamRow;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StatsRepository {

    /**
     * The window's requests, with the team of their key. Every query below starts from it. There is no upper bound:
     * nothing is newer than now, and the database's clock may be a little ahead of the gateway's.
     */
    private static final String WINDOW = """
            with window_log as (
                select log.*, api_key.team_id from request_log log join api_key on api_key.id = log.api_key_id
                where log.created_at >= :from
                  and (cast(:teamId as bigint) is null or api_key.team_id = :teamId))
            """;

    private static final String ANSWERED = "status < 400 and cache_result is distinct from 'EXACT'";
    private static final String CACHED = "status < 400 and cache_result = 'EXACT'";
    private static final String REJECTED = "status between 400 and 499";
    private static final String FAILED = "status >= 500";

    private final JdbcClient jdbc;

    public StatsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param hours  how far back from now the window reaches
     * @param teamId null for all teams
     */
    public Stats stats(int hours, Long teamId) {
        Duration bucket = bucketFor(hours);
        OffsetDateTime to = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
        OffsetDateTime from = to.minusHours(hours);
        return new Stats(from, to, (int) bucket.toMinutes(), summary(from, to, teamId),
                buckets(from, to, bucket, teamId), models(from, to, teamId), teams(from, to, teamId));
    }

    /** Around 12 to 30 buckets for each of the dashboard's windows. */
    static Duration bucketFor(int hours) {
        if (hours <= 1) {
            return Duration.ofMinutes(5);
        }
        if (hours <= 24) {
            return Duration.ofHours(1);
        }
        if (hours <= 7 * 24) {
            return Duration.ofHours(6);
        }
        return Duration.ofDays(1);
    }

    private Summary summary(OffsetDateTime from, OffsetDateTime to, Long teamId) {
        return query(WINDOW + """
                select count(*) as requests,
                       count(*) filter (where %s) as answered,
                       count(*) filter (where %s) as cached,
                       count(*) filter (where %s) as rejected,
                       count(*) filter (where status = 429) as rate_limited,
                       count(*) filter (where %s) as failed,
                       count(*) filter (where attempts > 1) as retried,
                       coalesce(sum(input_tokens), 0) as input_tokens,
                       coalesce(sum(output_tokens), 0) as output_tokens,
                       round(percentile_cont(0.5) within group (order by latency_ms) filter (where %s)) as p50_latency_ms,
                       round(percentile_cont(0.95) within group (order by latency_ms) filter (where %s)) as p95_latency_ms
                from window_log""".formatted(ANSWERED, CACHED, REJECTED, FAILED, ANSWERED, ANSWERED),
                from, to, teamId).query(Summary.class).single();
    }

    private List<Bucket> buckets(OffsetDateTime from, OffsetDateTime to, Duration bucket, Long teamId) {
        return query(WINDOW + """
                , starts as (
                    select generate_series(date_bin(cast(:bucket as interval), :from, timestamptz '2000-01-01Z'),
                                           :to, cast(:bucket as interval)) as start)
                select starts.start,
                       count(log.id) filter (where %s) as answered,
                       count(log.id) filter (where %s) as cached,
                       count(log.id) filter (where %s) as rejected,
                       count(log.id) filter (where %s) as failed,
                       round(percentile_cont(0.5) within group (order by latency_ms) filter (where %s)) as p50_latency_ms,
                       round(percentile_cont(0.95) within group (order by latency_ms) filter (where %s)) as p95_latency_ms
                from starts left join window_log log
                  on date_bin(cast(:bucket as interval), log.created_at, timestamptz '2000-01-01Z') = starts.start
                group by starts.start order by starts.start""".formatted(qualified(ANSWERED), qualified(CACHED),
                        qualified(REJECTED), qualified(FAILED), qualified(ANSWERED), qualified(ANSWERED)),
                from, to, teamId)
                .param("bucket", bucket.toMinutes() + " minutes")
                .query(Bucket.class).list();
    }

    private List<ModelRow> models(OffsetDateTime from, OffsetDateTime to, Long teamId) {
        return query(WINDOW + """
                select answered_model as model, count(*) as requests,
                       coalesce(sum(input_tokens), 0) as input_tokens,
                       coalesce(sum(output_tokens), 0) as output_tokens,
                       round(percentile_cont(0.95) within group (order by latency_ms) filter (where %s)) as p95_latency_ms
                from window_log where answered_model is not null
                group by answered_model order by requests desc, model""".formatted(ANSWERED), from, to, teamId)
                .query(ModelRow.class).list();
    }

    private List<TeamRow> teams(OffsetDateTime from, OffsetDateTime to, Long teamId) {
        return query(WINDOW + """
                select team.id as team_id, team.name as team, count(*) as requests,
                       count(*) filter (where %s) as cached,
                       count(*) filter (where %s) as rejected,
                       count(*) filter (where %s) as failed,
                       coalesce(sum(input_tokens), 0) as input_tokens,
                       coalesce(sum(output_tokens), 0) as output_tokens
                from window_log join team on team.id = window_log.team_id
                group by team.id, team.name order by requests desc, team""".formatted(CACHED, REJECTED, FAILED),
                from, to, teamId).query(TeamRow.class).list();
    }

    private JdbcClient.StatementSpec query(String sql, OffsetDateTime from, OffsetDateTime to, Long teamId) {
        return jdbc.sql(sql).param("from", from).param("to", to).param("teamId", teamId);
    }

    /** The conditions name columns that, in the bucket query, need the log's alias. */
    private static String qualified(String condition) {
        return condition.replace("status", "log.status").replace("cache_result", "log.cache_result");
    }
}
