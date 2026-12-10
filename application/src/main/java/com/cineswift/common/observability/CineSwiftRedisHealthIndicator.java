package com.cineswift.common.observability;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Health indicator for Redis supporting graceful degradation.
 *
 * <p>When Redis is available, reports {@code UP} with {@code mode: ONLINE}. When Redis is unavailable,
 * reports {@code UP} with {@code mode: DEGRADED_POSTGRES_FALLBACK}. This preserves overall application
 * readiness while alerting administrators that the system is operating using its database-backed
 * fallback mechanisms.</p>
 *
 * <p>Uses {@link StringRedisTemplate#execute(RedisCallback)} to ensure Redis connections are always
 * released back to the connection pool, even in failure scenarios.</p>
 */
@Component("redisHealthIndicator")
@Slf4j
public class CineSwiftRedisHealthIndicator implements HealthIndicator {

    private final StringRedisTemplate stringRedisTemplate;

    public CineSwiftRedisHealthIndicator(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public Health health() {
        try {
            long start = System.currentTimeMillis();
            String response = stringRedisTemplate.execute((RedisCallback<String>) connection -> connection.ping());
            long latencyMs = System.currentTimeMillis() - start;

            if ("PONG".equalsIgnoreCase(response)) {
                return Health.up()
                        .withDetail("mode", "ONLINE")
                        .withDetail("latencyMs", latencyMs)
                        .build();
            } else {
                return Health.up()
                        .withDetail("mode", "DEGRADED_POSTGRES_FALLBACK")
                        .withDetail("warning", "Redis ping returned unexpected response: " + response)
                        .withDetail("fallback", "PostgreSQL authoritative row locks active")
                        .build();
            }
        } catch (Exception ex) {
            log.warn("Redis health check failed (operating in DEGRADED_POSTGRES_FALLBACK mode): {}", ex.getMessage());
            return Health.up()
                    .withDetail("mode", "DEGRADED_POSTGRES_FALLBACK")
                    .withDetail("error", ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName())
                    .withDetail("fallback", "PostgreSQL authoritative row locks active")
                    .build();
        }
    }
}

