package org.example.llmgateway.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.Role;

/**
 * @param model     a name from the gateway's model catalogue, or "auto" to let the gateway choose
 * @param maxTokens output token limit including hidden reasoning, or null for the provider's default
 * @param cache     false to get a fresh answer that is not saved either; null means true
 */
public record ChatRequest(@NotBlank @Size(max = 100) String model, @NotEmpty List<@NotNull @Valid Message> messages,
                          @Positive Integer maxTokens, Boolean cache) {

    @JsonIgnore
    @AssertTrue(message = "the last message must have the role 'user'")
    public boolean isEndingWithUserMessage() {
        // Missing messages and roles are reported by their own constraints.
        return messages == null || messages.isEmpty() || messages.getLast() == null
                || messages.getLast().role() == null || messages.getLast().role() == Role.USER;
    }
}
