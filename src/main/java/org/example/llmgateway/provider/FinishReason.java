package org.example.llmgateway.provider;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum FinishReason {
    /** The model finished its answer. */
    @JsonProperty("stop") STOP,
    /** The answer was cut off by the token limit. */
    @JsonProperty("length") LENGTH,
    /** The model or the provider's content filter declined to answer. */
    @JsonProperty("refusal") REFUSAL,
    @JsonProperty("other") OTHER
}
