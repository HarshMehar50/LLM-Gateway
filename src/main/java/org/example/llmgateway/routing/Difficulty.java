package org.example.llmgateway.routing;

import java.util.List;

/** @param signals what in the prompt led to the verdict */
record Difficulty(boolean hard, List<String> signals) {
}
