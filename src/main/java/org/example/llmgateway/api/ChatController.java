package org.example.llmgateway.api;

import jakarta.validation.Valid;
import org.example.llmgateway.provider.ModelCatalog.Target;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.requestlog.RequestTrace;
import org.example.llmgateway.resilience.ChatFailedException;
import org.example.llmgateway.resilience.ResilientChatService;
import org.example.llmgateway.resilience.ResilientChatService.Answer;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatController {

    private final ResilientChatService chatService;

    public ChatController(ResilientChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/v1/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request,
                             @RequestAttribute(RequestTrace.ATTRIBUTE) RequestTrace trace) {
        trace.requested(request.model());
        Answer answer;
        try {
            answer = chatService.chat(request.model(), request.messages(), request.maxTokens());
        } catch (ChatFailedException e) {
            trace.failed(e);
            throw e;
        }
        trace.answered(answer);
        Target target = answer.target();
        ProviderResponse response = answer.response();
        return new ChatResponse(target.name(), target.provider().name(), target.providerModel(), response.content(),
                response.finishReason(), response.usage());
    }
}
