package com.github.youssefmarzoukk.tinyratelimiter.core;

import com.github.youssefmarzoukk.tinyratelimiter.storage.RateLimiterBackend;

import java.util.EnumMap;
import java.util.Map;

/**
 * Factory for creating rate limiter instances.
 * Caches limiter instances per algorithm to avoid recreating them.
 */
public class RateLimiterFactory {

    private final Map<RateLimitConfig.Algorithm, RateLimiter> limiters = new EnumMap<>(RateLimitConfig.Algorithm.class);

    public RateLimiterFactory(RateLimiterBackend backend) {
        limiters.put(RateLimitConfig.Algorithm.TOKEN_BUCKET, new TokenBucketRateLimiter(backend));
        limiters.put(RateLimitConfig.Algorithm.SLIDING_WINDOW, new SlidingWindowRateLimiter(backend));
        limiters.put(RateLimitConfig.Algorithm.FIXED_WINDOW, new FixedWindowRateLimiter(backend));
    }

    public RateLimiter getLimiter(RateLimitConfig.Algorithm algorithm) {
        RateLimiter limiter = limiters.get(algorithm);
        if (limiter == null) {
            throw new IllegalArgumentException("Unknown algorithm: " + algorithm);
        }
        return limiter;
    }

    public RateLimiter getLimiter(RateLimitConfig config) {
        return getLimiter(config.algorithm());
    }
}
