package org.example.llmgateway.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

final class BearerToken {

    private static final String SCHEME = "Bearer ";

    private BearerToken() {
    }

    static String from(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            throw new UnauthorizedException("Send a key in the header 'Authorization: Bearer <key>'");
        }
        return header.substring(SCHEME.length()).strip();
    }
}
