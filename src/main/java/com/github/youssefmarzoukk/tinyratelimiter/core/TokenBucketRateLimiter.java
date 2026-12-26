package com.github.youssefmarzoukk.tinyratelimiter.core;

import com.github.youssefmarzoukk.tinyratelimiter.storage.RateLimiterBackend;

import java.time.Instant;
import java.util.Optional;

// bucket fills up over time, each request takes 1 token, empty bucket = denied.
// lets clients burst a bit instead of getting hard-cut at the limit.
// thread safety is the backend's problem, not this class's.

public class TokenBucketRateLimiter implements RateLimiter {

    private final RateLimiterBackend backend;

    public TokenBucketRateLimiter(RateLimiterBackend backend) {
        this.backend = backend;
    }

    @Override
    public RateLimitResult isAllowed(String key, RateLimitConfig config) {
        long now = Instant.now().toEpochMilli();
        long windowMs = config.windowMillis();
        long limit = config.limit();
        long burst = config.burstCapacity();

        // backend returns [remainingTokens, resetTime] or empty if backend failed
        Optional<long[]> result = backend.tokenBucketCheck(key, now, windowMs, limit, burst);

        if (result.isEmpty()) {
            // backend down -> fail open. better than blocking everyone.
            // not configurable yet, would need a flag on RateLimitConfig
            return RateLimitResult.allowed(limit, limit, now + windowMs);
        }

        long remaining = result.get()[0];
        long resetTime = result.get()[1];

        if (remaining >= 0) {
            return RateLimitResult.allowed(remaining, limit, resetTime);
        } else {
            // calculate how long to wait until next token is available
            long retryAfter = calculateRetryAfter(now, resetTime, remaining);
            return RateLimitResult.denied(limit, resetTime, retryAfter);
        }
    }

    private long calculateRetryAfter(long now, long resetTime, long remaining) {
        // simple estimation: spread the remaining wait across deficit
        long timeUntilReset = Math.max(0, resetTime - now);
        long deficit = Math.abs(remaining);
        if (deficit == 0) deficit = 1;
        // don't return 0 - at least 1ms
        return Math.max(1, timeUntilReset / deficit);
    }

    @Override
    public String getAlgorithmName() {
        return "token-bucket";
    }
}
