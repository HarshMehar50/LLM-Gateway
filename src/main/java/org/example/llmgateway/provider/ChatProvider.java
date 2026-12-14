package org.example.llmgateway.provider;

/** Translates the gateway's request format to one model API. Implementations make a single attempt. */
public interface ChatProvider {

    /** The name used for this provider in the model catalogue. */
    String name();

    /** @throws ProviderException for every failure, whatever its cause */
    ProviderResponse chat(ProviderRequest request);
}
