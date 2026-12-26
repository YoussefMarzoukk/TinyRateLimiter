package com.github.youssefmarzoukk.tinyratelimiter.core;

import com.github.youssefmarzoukk.tinyratelimiter.storage.RateLimiterBackend;

import java.time.Instant;
import java.util.Optional;

/**
 * Counts requests per fixed time bucket (e.g. per minute). Cheapest of the
 * three to run but has the boundary problem - a client can do up to 2x
 * the limit if it times requests around the window edge.
 */
public class FixedWindowRateLimiter implements RateLimiter {

    private final RateLimiterBackend backend;

    public FixedWindowRateLimiter(RateLimiterBackend backend) {
        this.backend = backend;
    }

    @Override
    public RateLimitResult isAllowed(String key, RateLimitConfig config) {
        long now = Instant.now().toEpochMilli();
        long windowMs = config.windowMillis();
        long limit = config.limit();

        // bucket the timestamp into a window id, e.g. 1718700000000 / 60000
        long currentWindow = now / windowMs;
        String windowKey = key + ":" + currentWindow;
        long resetTime = (currentWindow + 1) * windowMs;

        Optional<Long> result = backend.fixedWindowIncrement(windowKey, limit);

        if (result.isEmpty()) {
            return RateLimitResult.allowed(limit, limit, resetTime);
        }

        long count = result.get();

        if (count <= limit) {
            long remaining = Math.max(0, limit - count);
            return RateLimitResult.allowed(remaining, limit, resetTime);
        } else {
            long retryAfter = Math.max(1, resetTime - now);
            return RateLimitResult.denied(limit, resetTime, retryAfter);
        }
    }

    @Override
    public String getAlgorithmName() {
        return "fixed-window";
    }
}
