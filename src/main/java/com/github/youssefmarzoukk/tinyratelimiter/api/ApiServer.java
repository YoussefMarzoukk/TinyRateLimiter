package com.github.youssefmarzoukk.tinyratelimiter.api;

import com.github.youssefmarzoukk.tinyratelimiter.config.AppConfig;
import com.github.youssefmarzoukk.tinyratelimiter.core.RateLimiterFactory;
import com.github.youssefmarzoukk.tinyratelimiter.storage.BackendFactory;
import com.github.youssefmarzoukk.tinyratelimiter.storage.RateLimiterBackend;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.servlet.ServletContextHandler;
import org.eclipse.jetty.servlet.ServletHolder;
import org.glassfish.jersey.servlet.ServletContainer;

import java.util.logging.Logger;

/**
 * Embedded Jetty server bootstrap. Went with Jetty + Jersey directly
 * instead of Spring Boot - smaller footprint and one less framework
 * to fight with for something this size.
 */
public class ApiServer {

    private static final Logger LOG = Logger.getLogger(ApiServer.class.getName());

    private final Server server;
    private final RateLimiterBackend backend;

    public ApiServer(AppConfig config, RateLimiterBackend backend, RateLimiterFactory limiterFactory) {
        this.backend = backend;

        server = new Server(config.port());

        ServletContextHandler context = new ServletContextHandler();
        context.setContextPath("/");
        server.setHandler(context);

        // Jersey Servlet
        ServletHolder jerseyServlet = context.addServlet(ServletContainer.class, "/*");
        jerseyServlet.setInitOrder(0);

        // Tell Jersey where to find our resources and providers
        jerseyServlet.setInitParameter(
                "jersey.config.server.provider.packages",
                "com.github.youssefmarzoukk.tinyratelimiter.api"
        );
        jerseyServlet.setInitParameter(
                "jersey.config.server.provider.classnames",
                GlobalExceptionMapper.class.getName()
        );

        // Register our resource with dependencies via a custom Application class
        // Actually, Jersey's HK2 makes this painful. Using a simpler approach:
        // Manual registration via ResourceConfig in a separate init.
        // Updated: using the AppResourceConfig approach below.

        LOG.info("Server configured on port " + config.port());
    }

    /**
     * Alternative constructor that sets up HK2 properly.
     */
    public static ApiServer create(AppConfig config) {
        RateLimiterBackend backend = createBackend(config);
        RateLimiterFactory factory = new RateLimiterFactory(backend);

        // Use our custom Application subclass for proper DI
        var server = new Server(config.port());
        var context = new ServletContextHandler();
        context.setContextPath("/");
        server.setHandler(context);

        var resourceConfig = new org.glassfish.jersey.server.ResourceConfig()
                .register(new RateLimitResource(factory, backend, config))
                .register(new GlobalExceptionMapper());

        var servlet = new ServletHolder(new ServletContainer(resourceConfig));
        servlet.setInitOrder(0);
        context.addServlet(servlet, "/*");

        return new ApiServer(server, backend);
    }

    private ApiServer(Server server, RateLimiterBackend backend) {
        this.server = server;
        this.backend = backend;
    }

    private static RateLimiterBackend createBackend(AppConfig config) {
        return switch (config.backendType().toLowerCase()) {
            case "redis" -> BackendFactory.createRedis(config.redisHost(), config.redisPort());
            case "memory" -> BackendFactory.createInMemory();
            default -> BackendFactory.createDefault();
        };
    }

    public void start() throws Exception {
        server.start();
        LOG.info("TinyRateLimiter started on port " + getPort());
        LOG.info("Backend: " + backend.getClass().getSimpleName());
        LOG.info("Health check: http://localhost:" + getPort() + "/health");
    }

    public void join() throws InterruptedException {
        server.join();
    }

    public void stop() throws Exception {
        backend.close();
        server.stop();
    }

    public boolean isRunning() {
        return server.isStarted();
    }

    public int getPort() {
        return server.getURI() != null && server.getURI().getPort() > 0
                ? server.getURI().getPort()
                : 8080;
    }

    // ---- Main entry point ----

    public static void main(String[] args) {
        try {
            AppConfig config = AppConfig.load();
            ApiServer server = ApiServer.create(config);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                LOG.info("Shutting down...");
                try {
                    server.stop();
                } catch (Exception e) {
                    LOG.warning("Error during shutdown: " + e.getMessage());
                }
            }));

            server.start();
            server.join();

        } catch (Exception e) {
            LOG.severe("Failed to start server: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
