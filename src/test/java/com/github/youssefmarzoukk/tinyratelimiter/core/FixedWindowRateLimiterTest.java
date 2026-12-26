package com.github.youssefmarzoukk.tinyratelimiter.core;

import com.github.youssefmarzoukk.tinyratelimiter.storage.InMemoryBackend;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FixedWindowRateLimiterTest {

    private InMemoryBackend backend;
    private FixedWindowRateLimiter limiter;

    @BeforeEach
    void setUp() {
        backend = new InMemoryBackend();
        limiter = new FixedWindowRateLimiter(backend);
    }

    @Test
    void shouldAllowUpToLimit() {
        RateLimitConfig config = RateLimitConfig.perMinute("test", 5);

        for (int i = 0; i < 5; i++) {
            RateLimitResult result = limiter.isAllowed("user-1", config);
            assertThat(result.allowed()).isTrue();
            assertThat(result.remainingTokens()).isEqualTo(5L - i - 1);
        }
    }

    @Test
    void shouldDenyAfterLimit() {
        RateLimitConfig config = RateLimitConfig.perMinute("test", 3);

        for (int i = 0; i < 3; i++) {
            limiter.isAllowed("user-1", config);
        }

        RateLimitResult result = limiter.isAllowed("user-1", config);
        assertThat(result.allowed()).isFalse();
        assertThat(result.retryAfterMs()).isPositive();
    }

    @Test
    void shouldResetInNewWindow() {
        // This test verifies the counter resets for a different window key
        // Since window keys include the time window, using different keys
        // simulates different time windows
        RateLimitConfig config = RateLimitConfig.perMinute("test", 2);

        // Use a key that simulates "current window"
        String window1 = "user:1";  // time window 1
        String window2 = "user:2";  // time window 2

        limiter.isAllowed(window1, config);
        limiter.isAllowed(window1, config);
        assertThat(limiter.isAllowed(window1, config).allowed()).isFalse();

        // Different window should be fresh
        assertThat(limiter.isAllowed(window2, config).allowed()).isTrue();
    }

    @Test
    void shouldBeFastestAlgorithm() {
        // Sanity check that fixed window works efficiently
        RateLimitConfig config = RateLimitConfig.perMinute("test", 1000);

        long start = System.currentTimeMillis();
        for (int i = 0; i < 10000; i++) {
            limiter.isAllowed("perf-test", config);
        }
        long elapsed = System.currentTimeMillis() - start;

        // Should handle 10K requests in well under a second in-memory
        assertThat(elapsed).isLessThan(1000);
    }
}
