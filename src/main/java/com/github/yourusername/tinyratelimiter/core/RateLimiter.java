package com.github.yourusername.tinyratelimiter.core;

/**
 * Generic rate limiter interface.
 * All implementations must be thread-safe.
 */
public interface RateLimiter {

    RateLimitResult isAllowed(String key, RateLimitConfig config);

    String getAlgorithmName();
}
