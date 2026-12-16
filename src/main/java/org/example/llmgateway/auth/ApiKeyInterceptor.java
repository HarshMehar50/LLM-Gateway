package org.example.llmgateway.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Lets only requests with a valid API key through, before their body is read. */
@Component
public class ApiKeyInterceptor implements HandlerInterceptor {

    private final ApiKeyService keys;

    public ApiKeyInterceptor(ApiKeyService keys) {
        this.keys = keys;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(Caller.ATTRIBUTE, keys.authenticate(BearerToken.from(request)));
        return true;
    }
}
