package org.example.llmgateway.resilience;

import java.time.Duration;

@FunctionalInterface
interface Sleeper {

    void sleep(Duration duration) throws InterruptedException;
}
