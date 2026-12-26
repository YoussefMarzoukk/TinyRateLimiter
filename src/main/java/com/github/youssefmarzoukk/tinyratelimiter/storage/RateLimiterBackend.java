package com.github.youssefmarzoukk.tinyratelimiter.storage;

import java.util.Optional;

/**
 * Storage backend for rate limiter state. Implementations need to be
 * thread-safe and the check+update has to happen atomically or you get
 * race conditions under load.
 *
 * Returns are Optional<long[]> instead of a DTO mostly to avoid extra
 * allocations on what's a hot path - bit ugly, works fine.
 */
public interface RateLimiterBackend {

    /**
     * @return [remainingTokens, resetTime], empty if backend unreachable
     */
    Optional<long[]> tokenBucketCheck(String key, long now, long windowMs, long limit, long burst);

    // returns [currentCount, oldestTimestampInWindow]
    Optional<long[]> slidingWindowCheck(String key, long now, long windowStart, long limit);

    // returns new count after increment
    Optional<Long> fixedWindowIncrement(String windowKey, long limit);

    boolean isHealthy();

    void close();
}
