package org.example.llmgateway.provider.mock;

import org.example.llmgateway.provider.ChatProvider;
import org.example.llmgateway.provider.FinishReason;
import org.example.llmgateway.provider.ProviderException;
import org.example.llmgateway.provider.ProviderRequest;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.provider.Usage;
import org.springframework.stereotype.Component;

/**
 * Answers locally by echoing the last message, so the gateway can run without keys or spending. Its model
 * {@value #FAILING_MODEL} always fails, to try out retries and fallback.
 */
@Component
public class MockProvider implements ChatProvider {

    static final String FAILING_MODEL = "mock-failing";

    @Override
    public String name() {
        return "mock";
    }

    @Override
    public ProviderResponse chat(ProviderRequest request) {
        if (request.model().equals(FAILING_MODEL)) {
            throw new ProviderException(ProviderException.Kind.UNAVAILABLE, "The mock provider failed on purpose");
        }
        String reply = "Mock reply to: " + request.messages().getLast().content();
        long inputTokens = request.messages().stream().mapToLong(message -> countWords(message.content())).sum();
        return new ProviderResponse(reply, FinishReason.STOP, new Usage(inputTokens, countWords(reply)));
    }

    /** Words stand in for tokens here. */
    private static long countWords(String text) {
        return text.strip().split("\\s+").length;
    }
}
