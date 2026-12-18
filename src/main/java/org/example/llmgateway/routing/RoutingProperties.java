package org.example.llmgateway.routing;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** The gateway models that smart routing chooses between. */
@Validated
@ConfigurationProperties("gateway.routing")
public record RoutingProperties(@NotBlank String easyModel, @NotBlank String hardModel) {
}
