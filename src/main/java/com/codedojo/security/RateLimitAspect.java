package com.codedojo.security;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.common.RateLimit;
import com.codedojo.common.RateLimitKeyResolver;
import com.codedojo.common.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;

/**
 * 限流切面只负责取主体、构造路由级 key 并执行策略；
 * local 与 deploy 的计数实现由 {@link RateLimiter} 适配器提供。
 */
@Slf4j
@Aspect
@Component
public class RateLimitAspect {

    private final RateLimiter rateLimiter;

    public RateLimitAspect(RateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @Around("@annotation(rateLimit)")
    public Object check(ProceedingJoinPoint joinPoint, RateLimit rateLimit) throws Throwable {
        Long userId = SecurityUtil.currentUserId();
        HttpServletRequest request = currentRequest();
        String key = request == null ? "unknown" : RateLimitKeyResolver.resolve(request, userId);
        long count = rateLimiter.increment(key, Duration.ofSeconds(rateLimit.windowSeconds()));
        if (count > rateLimit.limit()) {
            log.warn("rate limited: key={}, count={}", key, count);
            throw new BizException(ErrorCode.RATE_LIMITED);
        }
        return joinPoint.proceed();
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }
}
