package org.example.llmgateway.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param key protects the admin API; while it is blank, the admin API is closed */
@ConfigurationProperties("gateway.admin")
public record AdminProperties(String key) {
}
