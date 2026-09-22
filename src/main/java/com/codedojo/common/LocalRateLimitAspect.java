package com.codedojo.common;

import com.codedojo.security.SecurityUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

/** local profile 的单 JVM 限流实现；部署模式由 Redis 限流实现。 */
@Slf4j
@Aspect
@Component
@Profile("local")
public class LocalRateLimitAspect {
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock = Clock.systemUTC();

    @Around("@annotation(rateLimit)")
    public Object check(ProceedingJoinPoint joinPoint, RateLimit rateLimit) throws Throwable {
        Long userId = SecurityUtil.currentUserId();
        String key = (userId == null ? "anon" : userId) + ":" + currentUri();
        long now = clock.millis();
        Window window = windows.compute(key, (ignored, existing) -> {
            if (existing == null || now - existing.startedAt >= rateLimit.windowSeconds() * 1000L) {
                return new Window(now, 1);
            }
            return new Window(existing.startedAt, existing.count + 1);
        });
        if (window.count > rateLimit.limit()) {
            log.warn("local rate limited: key={}, count={}", key, window.count);
            throw new BizException(ErrorCode.RATE_LIMITED, "请求过于频繁，请稍后再试");
        }
        return joinPoint.proceed();
    }

    private String currentUri() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            return request.getRequestURI();
        }
        return "unknown";
    }

    private record Window(long startedAt, long count) {
    }
}
