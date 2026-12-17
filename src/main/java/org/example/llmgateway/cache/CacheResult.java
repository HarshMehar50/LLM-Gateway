package org.example.llmgateway.cache;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Where an answer came from. */
public enum CacheResult {
    /** Saved answer to an identical request. */
    @JsonProperty("exact") EXACT,
    /** Nothing saved, so a model was called. */
    @JsonProperty("miss") MISS,
    /** The caller asked not to use the cache. */
    @JsonProperty("bypass") BYPASS
}
