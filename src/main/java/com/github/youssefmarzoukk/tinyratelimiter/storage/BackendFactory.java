package com.github.youssefmarzoukk.tinyratelimiter.storage;

/**
 * Factory for creating storage backends.
 * Centralizes the logic for choosing between Redis and in-memory.
 */
public class BackendFactory {

    /**
     * Create a backend based on environment configuration.
     * If REDIS_URL env var is set, uses Redis. Otherwise falls back to in-memory.
     */
    public static RateLimiterBackend createDefault() {
        String redisUrl = System.getenv("REDIS_URL");
        if (redisUrl != null && !redisUrl.isBlank()) {
            try {
                return new RedisBackend(redisUrl);
            } catch (RuntimeException e) {
                System.err.println("WARNING: Failed to connect to Redis at " + redisUrl +
                        ", falling back to in-memory backend. Error: " + e.getMessage());
                return new InMemoryBackend();
            }
        }
        // Check for individual host/port env vars too
        String redisHost = System.getenv("REDIS_HOST");
        if (redisHost != null && !redisHost.isBlank()) {
            int redisPort = 6379;
            String portStr = System.getenv("REDIS_PORT");
            if (portStr != null) {
                try {
                    redisPort = Integer.parseInt(portStr);
                } catch (NumberFormatException ignored) {
                }
            }
            try {
                return new RedisBackend(redisHost, redisPort);
            } catch (RuntimeException e) {
                System.err.println("WARNING: Redis not available, using in-memory backend");
                return new InMemoryBackend();
            }
        }
        return new InMemoryBackend();
    }

    public static RateLimiterBackend createRedis(String host, int port) {
        return new RedisBackend(host, port);
    }

    public static RateLimiterBackend createInMemory() {
        return new InMemoryBackend();
    }
}
