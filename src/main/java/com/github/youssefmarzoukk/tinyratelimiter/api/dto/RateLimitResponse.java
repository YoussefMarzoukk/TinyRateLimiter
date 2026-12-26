package com.github.youssefmarzoukk.tinyratelimiter.api.dto;

/**
 * Response from a rate limit check.
 */
public record RateLimitResponse(
        boolean allowed,
        long remaining,
        long limit,
        long resetTime,
        long retryAfterMs,
        String algorithm
) {
}
