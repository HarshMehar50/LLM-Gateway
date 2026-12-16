package org.example.llmgateway.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

/** Lets only requests with the admin key through. */
@Component
public class AdminInterceptor implements HandlerInterceptor {

    private final String adminKey;

    public AdminInterceptor(AdminProperties properties) {
        this.adminKey = properties.key();
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!StringUtils.hasText(adminKey)) {
            throw new UnauthorizedException("The admin API is closed until GATEWAY_ADMIN_KEY is set");
        }
        byte[] sent = BearerToken.from(request).getBytes(StandardCharsets.UTF_8);
        // Takes the same time however much of the key is right, so it can't be guessed piece by piece.
        if (!MessageDigest.isEqual(sent, adminKey.getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthorizedException("The admin key is not valid");
        }
        return true;
    }
}
