package org.example.llmgateway.provider;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** @param models gateway model name to the provider model behind it */
@Validated
@ConfigurationProperties("gateway")
public record GatewayProperties(@NotEmpty Map<String, @Valid Model> models) {

    /** @param fallbacks gateway model names to try, in order, when this model keeps failing */
    public record Model(@NotBlank String provider, @NotBlank String providerModel,
                        @DefaultValue List<String> fallbacks) {
    }
}
