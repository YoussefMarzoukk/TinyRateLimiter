package com.github.youssefmarzoukk.tinyratelimiter.core;

/**
 * Result of a rate limit check.
 * Immutable record - using Java 17 feature.
 */
public record RateLimitResult(
        boolean allowed,
        long remainingTokens,
        long limit,
        long resetTimeMs,
        long retryAfterMs
) {
    /**
     * Convenience factory for allowed requests.
     */
    public static RateLimitResult allowed(long remaining, long limit, long resetTimeMs) {
        return new RateLimitResult(true, remaining, limit, resetTimeMs, 0);
    }

    /**
     * Convenience factory for denied requests.
     */
    public static RateLimitResult denied(long limit, long resetTimeMs, long retryAfterMs) {
        return new RateLimitResult(false, 0, limit, resetTimeMs, retryAfterMs);
    }
}
