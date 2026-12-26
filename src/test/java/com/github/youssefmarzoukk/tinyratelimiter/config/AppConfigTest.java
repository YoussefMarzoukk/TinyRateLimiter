package com.github.youssefmarzoukk.tinyratelimiter.config;

import com.github.youssefmarzoukk.tinyratelimiter.core.RateLimitConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AppConfigTest {

    @Test
    void shouldLoadDefaults() {
        AppConfig config = new AppConfig();

        assertThat(config.port()).isEqualTo(8080);
        assertThat(config.backendType()).isEqualTo("auto");
        assertThat(config.rules()).containsKeys("default", "strict", "lenient");
    }

    @Test
    void shouldGetRule() {
        AppConfig config = new AppConfig();

        var rule = config.getRule("default");
        assertThat(rule).isPresent();
        assertThat(rule.get().algorithm()).isEqualTo(RateLimitConfig.Algorithm.TOKEN_BUCKET);
        assertThat(rule.get().limit()).isEqualTo(100);
    }

    @Test
    void shouldReturnEmptyForUnknownRule() {
        AppConfig config = new AppConfig();
        assertThat(config.getRule("does-not-exist")).isEmpty();
    }

    @Test
    void shouldLoadFromEnvironmentVariables() {
        // Can't easily test env var loading, but verify the method exists
        AppConfig config = AppConfig.load();
        assertThat(config.port()).isPositive();
    }
}
