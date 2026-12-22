package org.example.llmgateway.provider;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum FinishReason {

    @JsonProperty("stop") STOP,

    @JsonProperty("length") LENGTH,

    @JsonProperty("refusal") REFUSAL,
    @JsonProperty("other") OTHER
}
