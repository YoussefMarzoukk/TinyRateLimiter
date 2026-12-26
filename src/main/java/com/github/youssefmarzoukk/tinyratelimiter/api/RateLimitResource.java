package com.github.youssefmarzoukk.tinyratelimiter.api;

import com.github.youssefmarzoukk.tinyratelimiter.api.dto.RateLimitRequest;
import com.github.youssefmarzoukk.tinyratelimiter.api.dto.RateLimitResponse;
import com.github.youssefmarzoukk.tinyratelimiter.config.AppConfig;
import com.github.youssefmarzoukk.tinyratelimiter.core.RateLimitConfig;
import com.github.youssefmarzoukk.tinyratelimiter.core.RateLimitResult;
import com.github.youssefmarzoukk.tinyratelimiter.core.RateLimiter;
import com.github.youssefmarzoukk.tinyratelimiter.core.RateLimiterFactory;
import com.github.youssefmarzoukk.tinyratelimiter.storage.RateLimiterBackend;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * REST API for rate limiting.
 *
 * POST /limit          - check if a request is allowed
 * GET  /health         - health check for the service + backend
 * GET  /rules          - list configured rules
 * POST /limit/{rule}   - same as /limit but rule comes from the path
 *
 * used POST for /limit since it mutates counter state, even though
 * it's technically a "read". GET felt wrong for something with side effects.
 */
@Path("/")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class RateLimitResource {

    private final RateLimiterFactory limiterFactory;
    private final RateLimiterBackend backend;
    private final AppConfig config;

    public RateLimitResource(RateLimiterFactory limiterFactory, RateLimiterBackend backend, AppConfig config) {
        this.limiterFactory = limiterFactory;
        this.backend = backend;
        this.config = config;
    }

    /**
     * Main rate limiting endpoint.
     */
    @POST
    @Path("limit")
    public Response checkLimit(RateLimitRequest request) {
        RateLimitConfig rule = config.getRule(request.rule())
                .orElseThrow(() -> new NotFoundException("Rule not found: " + request.rule()));

        RateLimiter limiter = limiterFactory.getLimiter(rule);
        RateLimitResult result = limiter.isAllowed(request.key(), rule);

        Response.Status status = result.allowed() ? Response.Status.OK : Response.Status.TOO_MANY_REQUESTS;

        RateLimitResponse response = new RateLimitResponse(
                result.allowed(),
                result.remainingTokens(),
                result.limit(),
                result.resetTimeMs(),
                result.retryAfterMs(),
                rule.algorithm().name().toLowerCase().replace("_", "-")
        );

        var builder = Response.status(status).entity(response);

        // Standard rate limit headers - these are what clients expect
        builder.header("X-RateLimit-Limit", result.limit());
        builder.header("X-RateLimit-Remaining", Math.max(0, result.remainingTokens()));
        builder.header("X-RateLimit-Reset", result.resetTimeMs());
        if (!result.allowed()) {
            builder.header("Retry-After", Math.max(1, result.retryAfterMs() / 1000));
        }

        return builder.build();
    }

    /**
     * Convenience endpoint - rule in path instead of body.
     */
    @POST
    @Path("limit/{rule}")
    public Response checkLimitWithRule(@PathParam("rule") String rule, Map<String, String> body) {
        String key = body.get("key");
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("key is required in request body");
        }
        return checkLimit(new RateLimitRequest(key, rule));
    }

    /**
     * Health check.
     */
    @GET
    @Path("health")
    public Response health() {
        boolean healthy = backend.isHealthy();
        Map<String, Object> status = Map.of(
                "status", healthy ? "UP" : "DOWN",
                "backend", backend.getClass().getSimpleName(),
                "timestamp", System.currentTimeMillis()
        );
        return Response.status(healthy ? Response.Status.OK : Response.Status.SERVICE_UNAVAILABLE)
                .entity(status)
                .build();
    }

    /**
     * List configured rules.
     */
    @GET
    @Path("rules")
    public Response getRules() {
        var rules = config.rules().entrySet().stream()
                .map(e -> Map.of(
                        "name", e.getKey(),
                        "algorithm", e.getValue().algorithm().name(),
                        "limit", e.getValue().limit(),
                        "window", e.getValue().window().toString()
                ))
                .collect(Collectors.toList());
        return Response.ok(Map.of("rules", rules)).build();
    }
}
