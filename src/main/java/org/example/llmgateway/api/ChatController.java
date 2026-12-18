package org.example.llmgateway.api;

import jakarta.validation.Valid;
import org.example.llmgateway.auth.Caller;
import org.example.llmgateway.cache.CachingChatService;
import org.example.llmgateway.cache.CachingChatService.Reply;
import org.example.llmgateway.provider.ModelCatalog.Target;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.requestlog.RequestTrace;
import org.example.llmgateway.resilience.ChatFailedException;
import org.example.llmgateway.routing.PromptRouter;
import org.example.llmgateway.routing.PromptRouter.Route;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatController {

    private final PromptRouter router;
    private final CachingChatService chatService;

    public ChatController(PromptRouter router, CachingChatService chatService) {
        this.router = router;
        this.chatService = chatService;
    }

    @PostMapping("/v1/chat")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request,
                             @RequestAttribute(Caller.ATTRIBUTE) Caller caller,
                             @RequestAttribute(RequestTrace.ATTRIBUTE) RequestTrace trace) {
        Route route = router.route(request.model(), request.messages());
        trace.requested(request.model(), route.reason());
        Reply reply;
        try {
            reply = chatService.chat(caller.teamId(), route.model(), request.messages(), request.maxTokens(),
                    !Boolean.FALSE.equals(request.cache()));
        } catch (ChatFailedException e) {
            trace.failed(e);
            throw e;
        }
        trace.answered(reply);
        Target target = reply.answer().target();
        ProviderResponse response = reply.answer().response();
        return new ChatResponse(target.name(), target.provider().name(), target.providerModel(), response.content(),
                response.finishReason(), response.usage(), reply.cacheResult());
    }
}
