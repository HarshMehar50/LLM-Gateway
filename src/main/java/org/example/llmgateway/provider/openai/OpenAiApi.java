package org.example.llmgateway.provider.openai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** The parts of OpenAI's chat completions format that the gateway uses. */
final class OpenAiApi {

    private OpenAiApi() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Request(String model, List<RequestMessage> messages,
                   @JsonProperty("max_completion_tokens") Integer maxCompletionTokens) {
    }

    record RequestMessage(String role, String content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Response(List<Choice> choices, TokenUsage usage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Choice(ResponseMessage message, @JsonProperty("finish_reason") String finishReason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResponseMessage(String content, String refusal) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TokenUsage(@JsonProperty("prompt_tokens") long promptTokens,
                      @JsonProperty("completion_tokens") long completionTokens) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorResponse(Error error) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Error(String message, String code) {
    }
}
