package com.github.youssefmarzoukk.tinyratelimiter.storage;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * In-memory backend, basically a ConcurrentHashMap per algorithm.
 * Fine for single instance / tests, no good across multiple JVMs -
 * use RedisBackend if you need that.
 */
public class InMemoryBackend implements RateLimiterBackend {

    private final Map<String, BucketState> tokenBuckets = new ConcurrentHashMap<>();

    // Sliding window state: queue of timestamps per key
    private final Map<String, Deque<Long>> slidingWindows = new ConcurrentHashMap<>();

    // Fixed window state: just a counter per window key
    private final Map<String, Long> fixedWindows = new ConcurrentHashMap<>();

    @Override
    public Optional<long[]> tokenBucketCheck(String key, long now, long windowMs, long limit, long burst) {
        BucketState state = tokenBuckets.computeIfAbsent(key, k -> new BucketState(burst, now));

        synchronized (state) {
            long elapsed = now - state.lastRefill;
            if (elapsed > 0) {
                // One token costs windowMs units of credit. Carry the rest across requests.
                double credit = (double) elapsed * limit + state.refillRemainder;
                long earned = (long) (credit / windowMs);
                state.tokens += Math.min(burst - state.tokens, earned);
                state.refillRemainder = state.tokens == burst ? 0 : (long) (credit % windowMs);
                state.lastRefill = now;
            }

            long resetTime = now + windowMs;

            if (state.tokens >= 1) {
                state.tokens--;
                return Optional.of(new long[]{state.tokens, resetTime});
            } else {
                // return negative to signal denied
                return Optional.of(new long[]{-1, resetTime});
            }
        }
    }

    @Override
    public Optional<long[]> slidingWindowCheck(String key, long now, long windowStart, long limit) {
        Deque<Long> timestamps = slidingWindows.computeIfAbsent(key, k -> new ConcurrentLinkedDeque<>());

        synchronized (timestamps) {
            // Remove timestamps outside the current window
            timestamps.removeIf(ts -> ts < windowStart);

            long count = timestamps.size();

            // Only add if within limit
            if (count < limit) {
                timestamps.add(now);
            }

            // Find oldest timestamp in window (for reset time calculation)
            long oldest = timestamps.isEmpty() ? 0 : timestamps.peekFirst();

            // Return count BEFORE this request so caller can decide
            return Optional.of(new long[]{count, oldest});
        }
    }

    @Override
    public Optional<Long> fixedWindowIncrement(String windowKey, long limit) {
        // computeIfAbsent + increment is atomic enough for our purposes
        // since each windowKey is unique to a time window
        Long newVal = fixedWindows.merge(windowKey, 1L, Long::sum);
        return Optional.of(newVal);
    }

    @Override
    public boolean isHealthy() {
        return true; // in-memory is always "healthy"
    }

    @Override
    public void close() {
        tokenBuckets.clear();
        slidingWindows.clear();
        fixedWindows.clear();
    }

    /**
     * Mutable state for token bucket entries.
     * Lock on this object for thread safety.
     */
    private static class BucketState {
        long tokens;
        long lastRefill;
        long refillRemainder;

        BucketState(long tokens, long lastRefill) {
            this.tokens = tokens;
            this.lastRefill = lastRefill;
        }
    }
}
