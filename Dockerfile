# Build stage
FROM eclipse-temurin:17-jdk-alpine AS builder

WORKDIR /app
COPY pom.xml .
COPY src ./src

# Download dependencies first (better layer caching)
RUN apk add --no-cache maven
RUN mvn dependency:go-offline -B
RUN mvn clean package -DskipTests -B

# Runtime stage
FROM eclipse-temurin:17-jre-alpine

WORKDIR /app
COPY --from=builder /app/target/tinyratelimiter-1.0.0.jar app.jar

# Run as non-root user
RUN addgroup -g 1001 -S ratelimiter && \
    adduser -S ratelimiter -u 1001
USER ratelimiter

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --start-period=10s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://localhost:8080/health || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
