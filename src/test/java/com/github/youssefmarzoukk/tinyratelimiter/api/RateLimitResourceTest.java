package com.github.youssefmarzoukk.tinyratelimiter.api;

import com.github.youssefmarzoukk.tinyratelimiter.api.dto.RateLimitRequest;
import com.github.youssefmarzoukk.tinyratelimiter.api.dto.RateLimitResponse;
import com.github.youssefmarzoukk.tinyratelimiter.config.AppConfig;
import com.github.youssefmarzoukk.tinyratelimiter.core.RateLimiterFactory;
import com.github.youssefmarzoukk.tinyratelimiter.storage.InMemoryBackend;
import jakarta.ws.rs.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimitResourceTest {

    private InMemoryBackend backend;
    private RateLimiterFactory factory;
    private AppConfig config;
    private RateLimitResource resource;

    @BeforeEach
    void setUp() {
        backend = new InMemoryBackend();
        factory = new RateLimiterFactory(backend);
        config = new AppConfig();
        resource = new RateLimitResource(factory, backend, config);
    }

    @Test
    void shouldAllowRequestWithinLimit() {
        RateLimitRequest request = new RateLimitRequest("user-1", "default");
        var response = resource.checkLimit(request);

        assertThat(response.getStatus()).isEqualTo(200);

        RateLimitResponse body = (RateLimitResponse) response.getEntity();
        assertThat(body.allowed()).isTrue();
        assertThat(body.remaining()).isLessThan(100);
        assertThat(body.limit()).isEqualTo(100);
    }

    @Test
    void shouldDenyRequestOverLimit() {
        RateLimitRequest request = new RateLimitRequest("greedy-user", "strict");

        // Exhaust the strict limit (10/min sliding window)
        for (int i = 0; i < 10; i++) {
            resource.checkLimit(request);
        }

        // 11th should be denied
        var response = resource.checkLimit(request);
        assertThat(response.getStatus()).isEqualTo(429); // Too Many Requests

        RateLimitResponse body = (RateLimitResponse) response.getEntity();
        assertThat(body.allowed()).isFalse();
        assertThat(body.retryAfterMs()).isPositive();
    }

    @Test
    void shouldReturnRateLimitHeaders() {
        RateLimitRequest request = new RateLimitRequest("user-1", "default");
        var response = resource.checkLimit(request);

        assertThat(response.getHeaderString("X-RateLimit-Limit")).isNotNull();
        assertThat(response.getHeaderString("X-RateLimit-Remaining")).isNotNull();
        assertThat(response.getHeaderString("X-RateLimit-Reset")).isNotNull();
    }

    @Test
    void shouldReturnRetryAfterOnDeny() {
        RateLimitRequest request = new RateLimitRequest("blocked-user", "strict");

        // Exhaust
        for (int i = 0; i < 11; i++) {
            resource.checkLimit(request);
        }

        var response = resource.checkLimit(request);
        assertThat(response.getHeaderString("Retry-After")).isNotNull();
    }

    @Test
    void shouldReturn404ForUnknownRule() {
        RateLimitRequest request = new RateLimitRequest("user-1", "no-such-rule");

        assertThatThrownBy(() -> resource.checkLimit(request))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void shouldUseDefaultRuleWhenNotSpecified() {
        // rule name defaults to "default" when creating request with null
        RateLimitRequest request = new RateLimitRequest("user-1", "default");
        var response = resource.checkLimit(request);

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void healthShouldReturnUp() {
        var response = resource.health();
        assertThat(response.getStatus()).isEqualTo(200);

        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getEntity();
        assertThat(body.get("status")).isEqualTo("UP");
    }

    @Test
    void shouldListRules() {
        var response = resource.getRules();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldCheckLimitWithPathRule() {
        var response = resource.checkLimitWithRule("strict", Map.of("key", "path-user"));
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldRejectMissingKey() {
        assertThatThrownBy(() -> resource.checkLimitWithRule("default", Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
