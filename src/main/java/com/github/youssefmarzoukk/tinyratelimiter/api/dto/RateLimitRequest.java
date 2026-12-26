package com.github.youssefmarzoukk.tinyratelimiter.api.dto;

/**
 * Request body for checking rate limits.
 */
public record RateLimitRequest(
        String key,       // the identifier to rate limit on (userId, IP, etc.)
        String rule       // which rule to apply (matches configured rule names)
) {
    public RateLimitRequest {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("key is required");
        }
        if (rule == null || rule.isBlank()) {
            rule = "default";
        }
    }
}
