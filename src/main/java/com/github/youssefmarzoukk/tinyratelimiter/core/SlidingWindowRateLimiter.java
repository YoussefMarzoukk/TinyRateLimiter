package com.github.youssefmarzoukk.tinyratelimiter.core;

import com.github.youssefmarzoukk.tinyratelimiter.storage.RateLimiterBackend;

import java.time.Instant;
import java.util.Optional;

// most accurate of the 3 algos, costs more memory (one entry per request
// in the window instead of a single counter). Redis side does the heavy
// lifting with ZREMRANGEBYSCORE/ZCARD/ZADD in one Lua call.
public class SlidingWindowRateLimiter implements RateLimiter {

    private final RateLimiterBackend backend;

    public SlidingWindowRateLimiter(RateLimiterBackend backend) {
        this.backend = backend;
    }

    @Override
    public RateLimitResult isAllowed(String key, RateLimitConfig config) {
        long now = Instant.now().toEpochMilli();
        long windowMs = config.windowMillis();
        long limit = config.limit();
        long windowStart = now - windowMs;

        Optional<long[]> result = backend.slidingWindowCheck(key, now, windowStart, limit);

        if (result.isEmpty()) {
            return RateLimitResult.allowed(limit, limit, now + windowMs);
        }

        long countBefore = result.get()[0];
        long oldestInWindow = result.get()[1];
        long resetTime = oldestInWindow > 0 ? oldestInWindow + windowMs : now + windowMs;

        // countBefore < limit means we successfully added this request
        if (countBefore < limit) {
            long remaining = Math.max(0, limit - countBefore - 1);
            return RateLimitResult.allowed(remaining, limit, resetTime);
        } else {
            long retryAfter = Math.max(1, resetTime - now);
            return RateLimitResult.denied(limit, resetTime, retryAfter);
        }
    }

    @Override
    public String getAlgorithmName() {
        return "sliding-window";
    }
}
