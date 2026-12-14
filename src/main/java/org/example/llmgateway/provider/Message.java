package org.example.llmgateway.provider;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record Message(@NotNull Role role, @NotBlank String content) {
}
