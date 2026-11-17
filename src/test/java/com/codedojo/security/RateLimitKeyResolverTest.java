package com.codedojo.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitKeyResolverTest {

    @Test
    void pathVariablesDoNotCreateSeparateRateLimitBuckets() {
        MockHttpServletRequest first = request("/api/questions/two-sum/submit");
        first.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                "/api/questions/{slug}/submit");
        MockHttpServletRequest second = request("/api/questions/three-sum/submit");
        second.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                "/api/questions/{slug}/submit");

        assertThat(RateLimitKeyResolver.resolve(first, 7L))
                .isEqualTo(RateLimitKeyResolver.resolve(second, 7L));
    }

    @Test
    void anonymousRequestsUseMethodAndRemoteAddress() {
        MockHttpServletRequest first = request("/api/auth/login");
        first.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/auth/login");
        MockHttpServletRequest second = request("/api/auth/login");
        second.setMethod("GET");
        second.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/auth/login");

        assertThat(RateLimitKeyResolver.resolve(first, null))
                .isNotEqualTo(RateLimitKeyResolver.resolve(second, null));

        MockHttpServletRequest otherIp = request("/api/auth/login");
        otherIp.setRemoteAddr("10.0.0.2");
        otherIp.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/auth/login");
        assertThat(RateLimitKeyResolver.resolve(first, null))
                .isNotEqualTo(RateLimitKeyResolver.resolve(otherIp, null));
    }

    private MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setRemoteAddr("10.0.0.1");
        return request;
    }
}
