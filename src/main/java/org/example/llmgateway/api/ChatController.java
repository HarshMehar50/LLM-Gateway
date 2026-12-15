package org.example.llmgateway.api;

import jakarta.validation.Valid;
import org.example.llmgateway.provider.ModelCatalog.Target;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.resilience.ResilientChatService;
import org.example.llmgateway.resilience.ResilientChatService.Answer;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatController {

    private final ResilientChatService chatService;

    public ChatController(ResilientChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/v1/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        Answer answer = chatService.chat(request.model(), request.messages(), request.maxTokens());
        Target target = answer.target();
        ProviderResponse response = answer.response();
        return new ChatResponse(target.name(), target.provider().name(), target.providerModel(), response.content(),
                response.finishReason(), response.usage());
    }
}
