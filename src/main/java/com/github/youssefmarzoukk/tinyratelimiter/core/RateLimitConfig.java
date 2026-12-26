package com.github.youssefmarzoukk.tinyratelimiter.core;

import java.time.Duration;
import java.util.Objects;

/**
 * Config for one rate limit rule - applies per user, per IP, per endpoint,
 * whatever the key ends up being upstream.
 */
public class RateLimitConfig {

    private final String name;           // human-readable rule name
    private final Algorithm algorithm;   // which algorithm to use
    private final long limit;            // max requests per window
    private final Duration window;       // the time window
    private final long burstCapacity;    // token bucket specific (max burst)

    public enum Algorithm {
        TOKEN_BUCKET,
        SLIDING_WINDOW,
        FIXED_WINDOW
    }

    public RateLimitConfig(String name, Algorithm algorithm, long limit, Duration window) {
        this(name, algorithm, limit, window, limit);
    }

    public RateLimitConfig(String name, Algorithm algorithm, long limit, Duration window, long burstCapacity) {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive");
        }
        if (window == null || window.isZero() || window.isNegative()) {
            throw new IllegalArgumentException("window must be a positive duration");
        }
        if (burstCapacity < limit) {
            throw new IllegalArgumentException("burstCapacity must be >= limit");
        }
        this.name = Objects.requireNonNull(name, "name cannot be null");
        this.algorithm = Objects.requireNonNull(algorithm, "algorithm cannot be null");
        this.limit = limit;
        this.window = window;
        this.burstCapacity = burstCapacity;
    }

    // --- builder-style factories for common patterns ---

    public static RateLimitConfig perSecond(String name, long limit) {
        return new RateLimitConfig(name, Algorithm.TOKEN_BUCKET, limit, Duration.ofSeconds(1));
    }

    public static RateLimitConfig perMinute(String name, long limit) {
        return new RateLimitConfig(name, Algorithm.TOKEN_BUCKET, limit, Duration.ofMinutes(1));
    }

    public static RateLimitConfig perMinuteSliding(String name, long limit) {
        return new RateLimitConfig(name, Algorithm.SLIDING_WINDOW, limit, Duration.ofMinutes(1));
    }

    // --- getters ---

    public String name() { return name; }
    public Algorithm algorithm() { return algorithm; }
    public long limit() { return limit; }
    public Duration window() { return window; }
    public long burstCapacity() { return burstCapacity; }

    public long windowMillis() { return window.toMillis(); }

    @Override
    public String toString() {
        return "RateLimitConfig{\"" + name + "\", " + algorithm +
               ", limit=" + limit + ", window=" + window + "}";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof RateLimitConfig that)) return false;
        return limit == that.limit &&
               burstCapacity == that.burstCapacity &&
               name.equals(that.name) &&
               algorithm == that.algorithm &&
               window.equals(that.window);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, algorithm, limit, window, burstCapacity);
    }
}
