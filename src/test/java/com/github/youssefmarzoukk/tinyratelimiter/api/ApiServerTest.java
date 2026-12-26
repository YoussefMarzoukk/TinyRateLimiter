package com.github.youssefmarzoukk.tinyratelimiter.api;

import com.github.youssefmarzoukk.tinyratelimiter.config.AppConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test that starts the actual server and makes HTTP requests.
 * This is slower than unit tests but gives us confidence the whole stack works.
 */
class ApiServerTest {

    private ApiServer server;
    private HttpClient client;
    private String baseUrl;

    @BeforeEach
    void setUp() throws Exception {
        // Use port 0 to let Jetty pick an available port
        AppConfig config = new AppConfig();
        config.setPort(0);
        server = ApiServer.create(config);
        server.start();

        // Wait for server to be ready
        Thread.sleep(200);

        int port = server.getPort();
        baseUrl = "http://localhost:" + port;

        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    @AfterEach
    void tearDown() throws Exception {
        server.stop();
    }

    @Test
    void shouldStartServer() {
        assertThat(server.isRunning()).isTrue();
    }

    @Test
    void shouldReturnHealthCheck() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/health"))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("UP");
    }

    @Test
    void shouldRateLimitRequest() throws Exception {
        String json = "{\"key\": \"test-user\", \"rule\": \"strict\"}";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/limit"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"allowed\":true");
        assertThat(response.headers().firstValue("X-RateLimit-Limit")).isPresent();
    }

    @Test
    void shouldDenyOverLimit() throws Exception {
        // "strict" rule: sliding window, 10 per minute
        String json = "{\"key\": \"greedy-user\", \"rule\": \"strict\"}";

        // Exhaust the strict limit (10/min)
        for (int i = 0; i < 10; i++) {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/limit"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            client.send(req, HttpResponse.BodyHandlers.ofString());
        }

        // 11th should be denied
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/limit"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(429);
        assertThat(response.body()).contains("\"allowed\":false");
    }

    @Test
    void shouldListRules() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/rules"))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("default");
        assertThat(response.body()).contains("strict");
    }

    @Test
    void shouldReturn404ForUnknownRule() throws Exception {
        String json = "{\"key\": \"test-user\", \"rule\": \"nonexistent\"}";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/limit"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(404);
    }
}
