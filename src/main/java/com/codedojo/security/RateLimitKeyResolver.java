package com.codedojo.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;

final class RateLimitKeyResolver {

    private RateLimitKeyResolver() {
    }

    static String resolve(HttpServletRequest request, Long userId) {
        String actor = userId == null
                ? "ip:" + request.getRemoteAddr()
                : "user:" + userId;
        Object matchedPattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String route = matchedPattern == null ? request.getRequestURI() : matchedPattern.toString();
        return request.getMethod() + ":" + route + ":" + actor;
    }
}
