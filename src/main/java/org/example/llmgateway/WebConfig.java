package org.example.llmgateway;

import org.example.llmgateway.auth.AdminInterceptor;
import org.example.llmgateway.auth.ApiKeyInterceptor;
import org.example.llmgateway.requestlog.RequestLogInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final ApiKeyInterceptor apiKeys;
    private final AdminInterceptor admin;
    private final RequestLogInterceptor requestLog;

    public WebConfig(ApiKeyInterceptor apiKeys, AdminInterceptor admin, RequestLogInterceptor requestLog) {
        this.apiKeys = apiKeys;
        this.admin = admin;
        this.requestLog = requestLog;
    }

    /** Interceptors run in this order, so only authenticated requests are logged. */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(admin).addPathPatterns("/admin/**");
        registry.addInterceptor(apiKeys).addPathPatterns("/v1/**");
        registry.addInterceptor(requestLog).addPathPatterns("/v1/chat");
    }
}
