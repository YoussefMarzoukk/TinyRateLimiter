package com.github.youssefmarzoukk.tinyratelimiter.config;

import com.github.youssefmarzoukk.tinyratelimiter.core.RateLimitConfig;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads config from a YAML file, env vars override whatever's in there.
 */
public class AppConfig {

    private int port = 8080;
    private String backendType = "auto"; // auto, redis, memory
    private String redisHost = "localhost";
    private int redisPort = 6379;
    private final Map<String, RateLimitConfig> rules = new LinkedHashMap<>();

    private static final Pattern DURATION_PATTERN = Pattern.compile("(\\d+)([smhd])");

    public AppConfig() {
        // Default rules - reasonable for most APIs
        rules.put("default", RateLimitConfig.perMinute("default", 100));
        rules.put("strict", RateLimitConfig.perMinuteSliding("strict", 10));
        rules.put("lenient", RateLimitConfig.perMinute("lenient", 1000));
    }

    public static AppConfig load() {
        AppConfig config = new AppConfig();

        // Try to load from file first
        try (InputStream is = AppConfig.class.getResourceAsStream("/ratelimiter.yaml")) {
            if (is != null) {
                config.loadFromYaml(is);
            }
        } catch (IOException e) {
            System.err.println("Warning: Could not load ratelimiter.yaml: " + e.getMessage());
        }

        // Override with environment variables
        config.loadFromEnv();

        return config;
    }

    @SuppressWarnings("unchecked")
    private void loadFromYaml(InputStream is) {
        org.yaml.snakeyaml.Yaml yaml = new org.yaml.snakeyaml.Yaml();
        Map<String, Object> data = yaml.load(is);
        if (data == null) return;

        if (data.containsKey("server")) {
            Map<String, Object> server = (Map<String, Object>) data.get("server");
            if (server.containsKey("port")) {
                port = (Integer) server.get("port");
            }
        }

        if (data.containsKey("storage")) {
            Map<String, Object> storage = (Map<String, Object>) data.get("storage");
            backendType = (String) storage.getOrDefault("type", "auto");
            redisHost = (String) storage.getOrDefault("redisHost", "localhost");
            redisPort = (Integer) storage.getOrDefault("redisPort", 6379);
        }

        if (data.containsKey("rules")) {
            List<Map<String, Object>> rulesList = (List<Map<String, Object>>) data.get("rules");
            rules.clear();
            for (Map<String, Object> ruleData : rulesList) {
                String name = (String) ruleData.get("name");
                String algoStr = ((String) ruleData.get("algorithm")).toUpperCase();
                long limit = ((Number) ruleData.get("limit")).longValue();
                String windowStr = (String) ruleData.get("window");

                RateLimitConfig.Algorithm algo = RateLimitConfig.Algorithm.valueOf(algoStr);
                Duration window = parseDuration(windowStr);

                RateLimitConfig rule = new RateLimitConfig(name, algo, limit, window);
                rules.put(name, rule);
            }
        }
    }

    private void loadFromEnv() {
        String portEnv = System.getenv("APP_PORT");
        if (portEnv != null) {
            try {
                port = Integer.parseInt(portEnv);
            } catch (NumberFormatException ignored) {
            }
        }

        String backendEnv = System.getenv("BACKEND_TYPE");
        if (backendEnv != null) {
            backendType = backendEnv;
        }
    }

    private static Duration parseDuration(String str) {
        Matcher m = DURATION_PATTERN.matcher(str.trim().toLowerCase());
        if (!m.matches()) {
            throw new IllegalArgumentException("Invalid duration: " + str + ". Use format like 1m, 30s, 1h");
        }
        long value = Long.parseLong(m.group(1));
        return switch (m.group(2)) {
            case "s" -> Duration.ofSeconds(value);
            case "m" -> Duration.ofMinutes(value);
            case "h" -> Duration.ofHours(value);
            case "d" -> Duration.ofDays(value);
            default -> throw new IllegalArgumentException("Unknown duration unit: " + m.group(2));
        };
    }

    // --- getters / setters ---

    public int port() { return port; }
    public void setPort(int port) { this.port = port; }
    public String backendType() { return backendType; }
    public String redisHost() { return redisHost; }
    public int redisPort() { return redisPort; }
    public Map<String, RateLimitConfig> rules() { return Collections.unmodifiableMap(rules); }

    public Optional<RateLimitConfig> getRule(String name) {
        return Optional.ofNullable(rules.get(name));
    }
}
