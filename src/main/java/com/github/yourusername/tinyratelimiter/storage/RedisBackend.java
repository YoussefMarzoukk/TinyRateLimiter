package com.github.yourusername.tinyratelimiter.storage;

import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.Protocol;
import redis.clients.jedis.exceptions.JedisConnectionException;

import java.util.Collections;
import java.util.Optional;

/**
 * Redis storage using Lua scripts so the check+update is one atomic op
 * (no race between reading the counter and writing it back).
 * Using Jedis here, mainly cause it's what I'd used before.
 */
public class RedisBackend implements RateLimiterBackend {

    private static final String KEY_PREFIX = "tinyrl:";

    // Lua script for token bucket - atomically refill, check, and consume
    private static final String TOKEN_BUCKET_SCRIPT = """
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local windowMs = tonumber(ARGV[2])
            local limit = tonumber(ARGV[3])
            local burst = tonumber(ARGV[4])

            local state = redis.call('HMGET', key, 'tokens', 'lastRefill')
            local tokens = tonumber(state[1])
            local lastRefill = tonumber(state[2])

            if tokens == nil then
                tokens = burst
                lastRefill = now
            else
                local elapsed = now - lastRefill
                if elapsed > 0 then
                    local refillRate = limit / windowMs
                    local toAdd = math.floor(elapsed * refillRate)
                    tokens = math.min(burst, tokens + toAdd)
                    lastRefill = now
                end
            end

            local remaining = tokens - 1
            local resetTime = now + windowMs

            if remaining >= 0 then
                redis.call('HMSET', key, 'tokens', remaining, 'lastRefill', lastRefill)
                redis.call('PEXPIRE', key, windowMs * 2)
                return {remaining, resetTime}
            else
                redis.call('HMSET', key, 'tokens', tokens, 'lastRefill', lastRefill)
                redis.call('PEXPIRE', key, windowMs * 2)
                return {-1, resetTime}
            end
            """;

    // Lua script for sliding window
    private static final String SLIDING_WINDOW_SCRIPT = """
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local windowStart = tonumber(ARGV[2])
            local limit = tonumber(ARGV[3])

            redis.call('ZREMRANGEBYSCORE', key, 0, windowStart)
            local countBefore = redis.call('ZCARD', key)

            local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
            local oldestTs = 0
            if #oldest > 0 then
                oldestTs = tonumber(oldest[2])
            end

            if countBefore < limit then
                redis.call('ZADD', key, now, now .. ':' .. redis.call('INCR', key .. ':seq'))
                redis.call('PEXPIRE', key, (now - windowStart) * 2)
            end

            return {countBefore, oldestTs}
            """;

    // Lua script for fixed window
    private static final String FIXED_WINDOW_SCRIPT = """
            local key = KEYS[1]
            local limit = tonumber(ARGV[1])
            local ttl = tonumber(ARGV[2])

            local count = redis.call('INCR', key)
            if count == 1 then
                redis.call('PEXPIRE', key, ttl)
            end

            return count
            """;

    private final JedisPool jedisPool;
    private final String tokenBucketSha;
    private final String slidingWindowSha;
    private final String fixedWindowSha;

    public RedisBackend(String host, int port) {
        this.jedisPool = createPool(host, port);

        // Pre-load Lua scripts and cache their SHA hashes
        // This is more efficient than sending the full script every time
        try (Jedis jedis = jedisPool.getResource()) {
            this.tokenBucketSha = jedis.scriptLoad(TOKEN_BUCKET_SCRIPT);
            this.slidingWindowSha = jedis.scriptLoad(SLIDING_WINDOW_SCRIPT);
            this.fixedWindowSha = jedis.scriptLoad(FIXED_WINDOW_SCRIPT);
        } catch (JedisConnectionException e) {
            throw new RuntimeException("Failed to connect to Redis at " + host + ":" + port +
                    ". Is Redis running?", e);
        }
    }

    public RedisBackend(String redisUrl) {
        // Parse redis://host:port format, or just host:port
        if (redisUrl.startsWith("redis://")) {
            redisUrl = redisUrl.substring("redis://".length());
        }
        String[] parts = redisUrl.split(":");
        String host = parts[0];
        int port = parts.length > 1 ? Integer.parseInt(parts[1]) : Protocol.DEFAULT_PORT;
        //noinspection redundancy
        this.jedisPool = createPool(host, port);

        try (Jedis jedis = jedisPool.getResource()) {
            this.tokenBucketSha = jedis.scriptLoad(TOKEN_BUCKET_SCRIPT);
            this.slidingWindowSha = jedis.scriptLoad(SLIDING_WINDOW_SCRIPT);
            this.fixedWindowSha = jedis.scriptLoad(FIXED_WINDOW_SCRIPT);
        } catch (JedisConnectionException e) {
            throw new RuntimeException("Failed to connect to Redis at " + host + ":" + port, e);
        }
    }

    private JedisPool createPool(String host, int port) {
        JedisPoolConfig config = new JedisPoolConfig();
        config.setMaxTotal(50);            // max connections
        config.setMaxIdle(20);             // idle connections
        config.setMinIdle(5);              // minimum idle
        config.setBlockWhenExhausted(true);
        config.setMaxWaitMillis(50);      // wait up to 50ms for connection
        return new JedisPool(config, host, port);
    }

    @Override
    public Optional<long[]> tokenBucketCheck(String key, long now, long windowMs, long limit, long burst) {
        try (Jedis jedis = jedisPool.getResource()) {
            @SuppressWarnings("unchecked")
            var result = (java.util.List<Long>) jedis.evalsha(tokenBucketSha,
                    Collections.singletonList(KEY_PREFIX + key),
                    args(String.valueOf(now), String.valueOf(windowMs), String.valueOf(limit), String.valueOf(burst)));
            return Optional.of(new long[]{result.get(0), result.get(1)});
        } catch (JedisConnectionException e) {
            return Optional.empty();
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<long[]> slidingWindowCheck(String key, long now, long windowStart, long limit) {
        try (Jedis jedis = jedisPool.getResource()) {
            var result = (java.util.List<Long>) jedis.evalsha(slidingWindowSha,
                    Collections.singletonList(KEY_PREFIX + key),
                    args(String.valueOf(now), String.valueOf(windowStart), String.valueOf(limit)));
            return Optional.of(new long[]{result.get(0), result.get(1)});
        } catch (JedisConnectionException e) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<Long> fixedWindowIncrement(String windowKey, long limit) {
        // For fixed window, we need TTL = window duration
        // We derive it from the key format: key:windowNumber
        // But we don't have windowMs here, so we use a reasonable default
        // of 1 hour max. Real deployments should set this properly.
        long ttlMs = 3600_000; // 1 hour default

        try (Jedis jedis = jedisPool.getResource()) {
            @SuppressWarnings("unchecked")
            var result = (Long) jedis.evalsha(fixedWindowSha,
                    Collections.singletonList(KEY_PREFIX + windowKey),
                    args(String.valueOf(limit), String.valueOf(ttlMs)));
            return Optional.of(result);
        } catch (JedisConnectionException e) {
            return Optional.empty();
        }
    }

    @Override
    public boolean isHealthy() {
        try (Jedis jedis = jedisPool.getResource()) {
            return "PONG".equals(jedis.ping());
        } catch (JedisConnectionException e) {
            return false;
        }
    }

    @Override
    public void close() {
        if (jedisPool != null && !jedisPool.isClosed()) {
            jedisPool.close();
        }
    }

    // helper to avoid typing fully qualified name everywhere
    @SafeVarargs
    private static java.util.List<String> args(String... items) {
        return java.util.List.of(items);
    }
}
