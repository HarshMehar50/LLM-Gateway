package org.example.llmgateway.auth;

import java.time.OffsetDateTime;

public record User(long id, long teamId, String name, OffsetDateTime createdAt) {
}
