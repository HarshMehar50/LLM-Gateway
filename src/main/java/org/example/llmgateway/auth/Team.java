package org.example.llmgateway.auth;

import java.time.OffsetDateTime;

public record Team(long id, String name, OffsetDateTime createdAt) {
}
