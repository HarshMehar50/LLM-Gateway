package org.example.llmgateway;

import org.example.llmgateway.auth.AdminInterceptor;
import org.example.llmgateway.auth.ApiKeyInterceptor;
import org.example.llmgateway.limit.RateLimitInterceptor;
import org.example.llmgateway.requestlog.RequestLogInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ApiKeyInterceptor apiKeys;
    private final AdminInterceptor admin;
    private final RequestLogInterceptor requestLog;
    private final RateLimitInterceptor rateLimit;

    public WebConfig(ApiKeyInterceptor apiKeys, AdminInterceptor admin, RequestLogInterceptor requestLog,
                     RateLimitInterceptor rateLimit) {
        this.apiKeys = apiKeys;
        this.admin = admin;
        this.requestLog = requestLog;
        this.rateLimit = rateLimit;
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/", "/dashboard.html");
        registry.addRedirectViewController("/dashboard", "/dashboard.html");
    }

    /** Interceptors run in this order, so only authenticated requests are logged, and rate limited ones are too. */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(admin).addPathPatterns("/admin/**");
        registry.addInterceptor(apiKeys).addPathPatterns("/v1/**");
        registry.addInterceptor(requestLog).addPathPatterns("/v1/chat");
        registry.addInterceptor(rateLimit).addPathPatterns("/v1/chat");
    }
}
