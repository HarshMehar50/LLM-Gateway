package org.example.llmgateway.requestlog;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.llmgateway.auth.Caller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Logs every authenticated chat request once its response is known, including the rejected ones. */
@Component
public class RequestLogInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(RequestLogInterceptor.class);

    private final RequestLogRepository repository;

    public RequestLogInterceptor(RequestLogRepository repository) {
        this.repository = repository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(RequestTrace.ATTRIBUTE, new RequestTrace());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception unhandled) {
        Caller caller = (Caller) request.getAttribute(Caller.ATTRIBUTE);
        RequestTrace trace = (RequestTrace) request.getAttribute(RequestTrace.ATTRIBUTE);
        // An unhandled exception becomes a 500 only after this point.
        int status = unhandled == null ? response.getStatus() : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        try {
            repository.save(caller.keyId(), trace, status);
        } catch (DataAccessException e) {
            // The caller already has an answer; a missing log line must not take it away.
            log.error("Could not log a request of key {}", caller.keyId(), e);
        }
    }
}
