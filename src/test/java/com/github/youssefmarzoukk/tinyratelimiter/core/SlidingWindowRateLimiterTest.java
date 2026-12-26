package com.github.youssefmarzoukk.tinyratelimiter.core;

import com.github.youssefmarzoukk.tinyratelimiter.storage.InMemoryBackend;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SlidingWindowRateLimiterTest {

    private InMemoryBackend backend;
    private SlidingWindowRateLimiter limiter;

    @BeforeEach
    void setUp() {
        backend = new InMemoryBackend();
        limiter = new SlidingWindowRateLimiter(backend);
    }

    @Test
    void shouldAllowUpToLimit() {
        RateLimitConfig config = RateLimitConfig.perMinuteSliding("test", 5);

        for (int i = 0; i < 5; i++) {
            RateLimitResult result = limiter.isAllowed("user-1", config);
            assertThat(result.allowed()).isTrue();
        }
    }

    @Test
    void shouldDenyAfterLimit() {
        RateLimitConfig config = RateLimitConfig.perMinuteSliding("test", 3);

        for (int i = 0; i < 3; i++) {
            limiter.isAllowed("user-1", config);
        }

        RateLimitResult result = limiter.isAllowed("user-1", config);
        assertThat(result.allowed()).isFalse();
    }

    @Test
    void shouldTrackRequestCountCorrectly() {
        RateLimitConfig config = RateLimitConfig.perMinuteSliding("test", 10);

        RateLimitResult result = null;
        for (int i = 0; i < 5; i++) {
            result = limiter.isAllowed("user-1", config);
        }

        // After 5 requests with limit 10, should have 5 remaining
        assertThat(result).isNotNull();
        assertThat(result.remainingTokens()).isEqualTo(10 - 5);
    }

    @Test
    void shouldIsolateKeys() {
        RateLimitConfig config = RateLimitConfig.perMinuteSliding("test", 2);

        limiter.isAllowed("key-a", config);
        limiter.isAllowed("key-a", config);

        // key-a exhausted
        assertThat(limiter.isAllowed("key-a", config).allowed()).isFalse();

        // key-b should still work
        assertThat(limiter.isAllowed("key-b", config).allowed()).isTrue();
    }
}
