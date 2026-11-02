package com.codedojo.common;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class LocalRateLimiterTest {

    @Test
    void countResetsAfterTheWindowExpires() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-02T00:00:00Z"));
        LocalRateLimiter limiter = new LocalRateLimiter(clock);

        assertThat(limiter.increment("key", Duration.ofSeconds(60))).isEqualTo(1);
        assertThat(limiter.increment("key", Duration.ofSeconds(60))).isEqualTo(2);

        clock.advance(Duration.ofSeconds(61));

        assertThat(limiter.increment("key", Duration.ofSeconds(60))).isEqualTo(1);
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
