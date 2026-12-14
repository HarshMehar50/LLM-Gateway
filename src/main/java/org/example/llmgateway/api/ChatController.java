package org.example.llmgateway.api;

import jakarta.validation.Valid;
import org.example.llmgateway.provider.ModelCatalog;
import org.example.llmgateway.provider.ModelCatalog.Target;
import org.example.llmgateway.provider.ProviderRequest;
import org.example.llmgateway.provider.ProviderResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatController {

    private final ModelCatalog catalog;

    public ChatController(ModelCatalog catalog) {
        this.catalog = catalog;
    }

    @PostMapping("/v1/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        Target target = catalog.resolve(request.model());
        ProviderResponse response = target.provider()
                .chat(new ProviderRequest(target.providerModel(), request.messages(), request.maxTokens()));
        return new ChatResponse(target.name(), target.provider().name(), target.providerModel(), response.content(),
                response.finishReason(), response.usage());
    }
}
