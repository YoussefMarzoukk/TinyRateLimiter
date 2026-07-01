# TinyRateLimiter

Distributed rate limiter, three algorithms, Redis or in-memory backend, plain REST API in front of it.

Built it mostly to actually understand rate limiting instead of just dropping a library in - the Lua scripting for atomicity, the tradeoffs between token bucket / sliding window / fixed window, that kind of stuff.

**Algorithms:** Token Bucket, Sliding Window, Fixed Window
**Backends:** Redis (distributed) or in memory (single instance / tests)

## Running it

Docker compose is the easy way:

```bash
git clone https://github.com/YoussefMarzoukk/TinyRateLimiter.git
cd TinyRateLimiter
docker-compose up
```

API comes up on `http://localhost:8080`.

Or manually (needs Java 17 + Maven 3.8+):

```bash
mvn clean package

# in-memory, no redis needed
java -jar target/tinyratelimiter-1.0.0.jar

# with redis
REDIS_URL=redis://localhost:6379 java -jar target/tinyratelimiter-1.0.0.jar
```

## API

```bash
curl -X POST http://localhost:8080/limit \
  -H "Content-Type: application/json" \
  -d '{"key": "user-123", "rule": "default"}'
```

```json
{
  "allowed": true,
  "remaining": 95,
  "limit": 100,
  "resetTime": 1704067200000,
  "retryAfterMs": 0,
  "algorithm": "token-bucket"
}
```

429 responses include a `Retry-After` header. There's also `/health` and `/rules`.

## Algorithms

| Algorithm | Good for | Memory | Redis ops |
|---|---|---|---|
| Token bucket | general purpose, allows bursts | O(1) | 1 HMSET |
| Sliding window | strict/fair limiting | O(n) | ZREM+ZADD+ZCARD |
| Fixed window | high throughput, coarse limits | O(1) | 1 INCR |

Fixed window can let through ~2x the limit right at the window boundary, that's the known tradeoff for being cheap.

Redis side runs everything as a Lua script so the check-and-update is one atomic op - no race between two clients reading/writing the same counter. Scripts get cached by SHA so we're not re-sending them every call.

If Redis is down the limiter fails open (lets the request through) rather than blocking everything - figured an outage shouldn't take down unrelated traffic. Would want this configurable in a real deployment.

## Config

`src/main/resources/ratelimiter.yaml`:

```yaml
rules:
  - name: default
    algorithm: token_bucket
    limit: 100
    window: 1m

  - name: strict
    algorithm: sliding_window
    limit: 10
    window: 1s

  - name: api-keys
    algorithm: fixed_window
    limit: 10000
    window: 1h
```

Env vars override the yaml: `APP_PORT`, `REDIS_URL`, `BACKEND_TYPE` (redis/memory/auto).

## Layout

```
src/main/java/.../
  api/       JAX-RS resources + jetty bootstrap
  core/      the 3 algorithms
  storage/   redis (lua) + in-memory backends
  config/    yaml + env config
src/test/    unit + a concurrency test for token bucket
benchmark/   load-test.py, stdlib only
```

## Load test

```bash
python benchmark/load-test.py --rps 1000 --duration 10 --threads 10
```

On my laptop, in-memory backend, ~840 actual rps with 10 threads, p99 around 2ms.

## Notes on a few choices

- Jetty + Jersey directly instead of Spring Boot, mostly just to keep the jar small and avoid pulling in a framework for something this size.
- Jedis instead of Lettuce - blocking client is fine since calls here are sub-ms anyway, and Jedis's API is simpler for what we need.
- Used Java records for the immutable result/response types, regular classes where I wanted validation logic.

## TODO

- Redis Cluster support
- /metrics endpoint
- structured (json) logging
- maybe compare against Bucket4j at some point

## License

MIT
