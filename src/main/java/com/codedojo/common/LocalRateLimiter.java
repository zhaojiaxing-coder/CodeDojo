package com.codedojo.common;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Profile("local")
public class LocalRateLimiter implements RateLimiter {

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public LocalRateLimiter() {
        this(Clock.systemUTC());
    }

    LocalRateLimiter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public long increment(String key, Duration windowDuration) {
        long now = clock.millis();
        Window window = windows.compute(key, (ignored, existing) -> {
            if (existing == null || existing.expiresAt() <= now) {
                return new Window(1, now + windowDuration.toMillis());
            }
            return new Window(existing.count() + 1, existing.expiresAt());
        });
        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
        }
        return window.count();
    }

    private record Window(long count, long expiresAt) {
    }
}
