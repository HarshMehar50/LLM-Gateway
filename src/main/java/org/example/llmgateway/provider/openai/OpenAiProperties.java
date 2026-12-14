package org.example.llmgateway.provider.openai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** @param apiKey may be blank, in which case only calls to OpenAI models fail */
@Validated
@ConfigurationProperties("gateway.openai")
public record OpenAiProperties(@NotBlank String baseUrl, String apiKey, @NotNull Duration connectTimeout,
                               @NotNull Duration readTimeout) {
}
