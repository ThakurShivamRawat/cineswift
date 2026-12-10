# ==============================================================================
# CineSwift Backend - Multi-Stage Production Dockerfile
# Runtime: Java 25 (Eclipse Temurin)
# Build Tool: Maven Wrapper (mvnw)
# User: Non-root system user 'cineswift'
# ==============================================================================

# ------------------------------------------------------------------------------
# Stage 1: Build Application Artifact
# ------------------------------------------------------------------------------
FROM eclipse-temurin:25-jdk AS builder

WORKDIR /build

# Copy Maven wrapper configuration and descriptor first for optimal layer caching
COPY .mvn .mvn
COPY mvnw pom.xml ./

# Normalize line endings and ensure execute permissions for Windows checkouts
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw

# Resolve and download Maven project dependencies
RUN ./mvnw dependency:go-offline -B

# Copy complete application source code
COPY src src

# Build and package executable Spring Boot JAR archive (skipping unit/integration tests)
RUN ./mvnw package -DskipTests -B

# ------------------------------------------------------------------------------
# Stage 2: Minimal Production Runtime
# ------------------------------------------------------------------------------
FROM eclipse-temurin:25-jre

WORKDIR /app

# Install curl for container health check probes and clean apt cache
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# Create a dedicated non-root service user and group for security isolation
RUN groupadd -r cineswift && useradd -r -g cineswift -m -s /bin/bash cineswift

# Copy compiled executable JAR from builder stage
COPY --from=builder /build/target/application-*.jar app.jar

# Enforce non-root ownership on application directory
RUN chown -R cineswift:cineswift /app

# Switch to unprivileged system user
USER cineswift

# Expose standard CineSwift HTTP application port
EXPOSE 8080

# Configure JVM flags for container resource constraints and heap ergonomics
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0"

# Start Spring Boot application with graceful SIGTERM shutdown support
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
