package org.example.llmgateway.dashboard;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Figures for the dashboard over one time window. "Answered" means a model was called and succeeded; "rejected" is a
 * 4xx such as an invalid request or a rate limit; "failed" is a 5xx, when no model could answer.
 */
public record Stats(OffsetDateTime from, OffsetDateTime to, int bucketMinutes, Summary summary, List<Bucket> buckets,
                    List<ModelRow> models, List<TeamRow> teams) {

    /** Latencies are of answers that came from a model, so cache hits and rejections don't flatter them. */
    public record Summary(long requests, long answered, long cached, long rejected, long rateLimited, long failed,
                          long retried, long inputTokens, long outputTokens, Long p50LatencyMs, Long p95LatencyMs) {
    }

    public record Bucket(OffsetDateTime start, long answered, long cached, long rejected, long failed,
                         Long p50LatencyMs, Long p95LatencyMs) {
    }

    public record ModelRow(String model, long requests, long inputTokens, long outputTokens, Long p95LatencyMs) {
    }

    public record TeamRow(long teamId, String team, long requests, long cached, long rejected, long failed,
                          long inputTokens, long outputTokens) {
    }
}
