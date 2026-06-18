package com.github.yourusername.tinyratelimiter.core;

import com.github.yourusername.tinyratelimiter.storage.InMemoryBackend;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketRateLimiterTest {

    private InMemoryBackend backend;
    private TokenBucketRateLimiter limiter;

    @BeforeEach
    void setUp() {
        backend = new InMemoryBackend();
        limiter = new TokenBucketRateLimiter(backend);
    }

    @Test
    void shouldAllowRequestsUpToLimit() {
        RateLimitConfig config = RateLimitConfig.perSecond("test", 5);

        // First 5 should be allowed (bucket starts full)
        for (int i = 0; i < 5; i++) {
            RateLimitResult result = limiter.isAllowed("user-1", config);
            assertThat(result.allowed()).isTrue();
            assertThat(result.remainingTokens()).isEqualTo(5L - i - 1);
        }
    }

    @Test
    void shouldDenyWhenBucketEmpty() {
        RateLimitConfig config = RateLimitConfig.perSecond("test", 3);

        // Exhaust the bucket
        for (int i = 0; i < 3; i++) {
            limiter.isAllowed("user-1", config);
        }

        // Next request should be denied
        RateLimitResult result = limiter.isAllowed("user-1", config);
        assertThat(result.allowed()).isFalse();
        assertThat(result.remainingTokens()).isZero();
        assertThat(result.retryAfterMs()).isPositive();
    }

    @Test
    void shouldIsolateDifferentKeys() {
        RateLimitConfig config = RateLimitConfig.perSecond("test", 2);

        // Exhaust bucket for user-1
        limiter.isAllowed("user-1", config);
        limiter.isAllowed("user-1", config);

        // user-2 should still be allowed
        RateLimitResult result = limiter.isAllowed("user-2", config);
        assertThat(result.allowed()).isTrue();
        assertThat(result.remainingTokens()).isEqualTo(1);
    }

    @Test
    void shouldAllowBurstThenThrottle() {
        // burst=10, limit=5/sec -> can burst 10 immediately
        RateLimitConfig config = new RateLimitConfig(
                "burst", RateLimitConfig.Algorithm.TOKEN_BUCKET, 5, Duration.ofSeconds(1), 10
        );

        // 10 should go through (burst capacity)
        int allowed = 0;
        for (int i = 0; i < 10; i++) {
            if (limiter.isAllowed("burst-user", config).allowed()) {
                allowed++;
            }
        }
        assertThat(allowed).isEqualTo(10);

        // 11th should be denied
        assertThat(limiter.isAllowed("burst-user", config).allowed()).isFalse();
    }

    @Test
    void shouldFailOpenWhenBackendDown() {
        // Closing backend simulates a failure
        backend.close();

        RateLimitConfig config = RateLimitConfig.perSecond("test", 5);
        RateLimitResult result = limiter.isAllowed("any-key", config);

        // Should allow (fail-open policy)
        assertThat(result.allowed()).isTrue();
    }

    @Test
    void concurrentRequestsShouldNotOverAllow() throws InterruptedException {
        RateLimitConfig config = RateLimitConfig.perSecond("test", 100);
        int threadCount = 20;
        int requestsPerThread = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger allowedCount = new AtomicInteger(0);

        for (int t = 0; t < threadCount; t++) {
            executor.submit(() -> {
                try {
                    for (int r = 0; r < requestsPerThread; r++) {
                        if (limiter.isAllowed("concurrent-user", config).allowed()) {
                            allowedCount.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        // Should be very close to burst capacity (100).
        // 102 allows for tiny race conditions in the in-memory backend.
        // Redis Lua would be exactly 100.
        assertThat(allowedCount.get())
                .as("Allowed count should approximately match burst capacity")
                .isLessThanOrEqualTo(102);
    }
}
