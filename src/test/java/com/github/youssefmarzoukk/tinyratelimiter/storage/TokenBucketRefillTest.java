package com.github.youssefmarzoukk.tinyratelimiter.storage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import redis.clients.jedis.Jedis;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketRefillTest {

    @Nested
    class InMemory extends RefillChecks {
        InMemory() {
            super(new InMemoryBackend());
        }
    }

    @Nested
    @EnabledIfEnvironmentVariable(named = "TINYRL_TEST_REDIS_PORT", matches = "[0-9]+")
    class Redis extends RefillChecks {
        Redis() {
            super(new RedisBackend("127.0.0.1", Integer.parseInt(System.getenv("TINYRL_TEST_REDIS_PORT"))));
        }

        @Test
        void readsBucketsCreatedBeforeRemaindersWereStored() {
            int port = Integer.parseInt(System.getenv("TINYRL_TEST_REDIS_PORT"));
            try (Jedis jedis = new Jedis("127.0.0.1", port)) {
                jedis.hset("tinyrl:" + key, Map.of("tokens", "0", "lastRefill", "1000"));
                jedis.pexpire("tinyrl:" + key, 10_000);
            }

            assertThat(remainingAt(1500, 1, 1)).isEqualTo(-1);
            assertThat(remainingAt(2000, 1, 1)).isZero();
        }
    }

    abstract static class RefillChecks {
        final String key = "refill-" + UUID.randomUUID();
        private final RateLimiterBackend backend;

        RefillChecks(RateLimiterBackend backend) {
            this.backend = backend;
        }

        @AfterEach
        void closeBackend() {
            backend.close();
        }

        @Test
        void frequentDeniedRequestsStillEarnATokenAfterOneSecond() {
            assertThat(remainingAt(0, 1, 1)).isZero();
            for (int ms = 100; ms < 1000; ms += 100) {
                assertThat(remainingAt(ms, 1, 1)).as("at %d ms", ms).isEqualTo(-1);
            }
            assertThat(remainingAt(1000, 1, 1)).isZero();
            assertThat(remainingAt(1000, 1, 1)).isEqualTo(-1);
        }

        @Test
        void threeTokensPerSecondRefillAtTheFirstEligibleMillisecond() {
            assertThat(remainingAt(0, 3, 3)).isEqualTo(2);
            assertThat(remainingAt(0, 3, 3)).isEqualTo(1);
            assertThat(remainingAt(0, 3, 3)).isZero();

            assertThat(remainingAt(333, 3, 3)).isEqualTo(-1);
            assertThat(remainingAt(334, 3, 3)).isZero();
            assertThat(remainingAt(666, 3, 3)).isEqualTo(-1);
            assertThat(remainingAt(667, 3, 3)).isZero();
            assertThat(remainingAt(999, 3, 3)).isEqualTo(-1);
            assertThat(remainingAt(1000, 3, 3)).isZero();
        }

        @Test
        void fullBucketDiscardsSurplusCredit() {
            assertThat(remainingAt(0, 1, 2)).isEqualTo(1);
            assertThat(remainingAt(1500, 1, 2)).isEqualTo(1);
            assertThat(remainingAt(1500, 1, 2)).isZero();
            assertThat(remainingAt(2000, 1, 2)).isEqualTo(-1);
            assertThat(remainingAt(2500, 1, 2)).isZero();
        }

        @Test
        void anOlderTimestampDoesNotRefillTheSameIntervalTwice() {
            assertThat(remainingAt(1000, 1, 1)).isZero();
            assertThat(remainingAt(1600, 1, 1)).isEqualTo(-1);
            assertThat(remainingAt(1200, 1, 1)).isEqualTo(-1);
            assertThat(remainingAt(1999, 1, 1)).isEqualTo(-1);
            assertThat(remainingAt(2000, 1, 1)).isZero();
        }

        long remainingAt(long now, long limit, long burst) {
            return backend.tokenBucketCheck(key, now, 1000, limit, burst).orElseThrow()[0];
        }
    }
}
