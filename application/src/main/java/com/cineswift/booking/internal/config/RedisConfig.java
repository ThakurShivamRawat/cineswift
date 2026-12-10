package com.cineswift.booking.internal.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class RedisConfig {

    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

    @Bean
    @ConditionalOnMissingBean
    public Clock clock(
            @Value("${cineswift.business-timezone:Asia/Kolkata}") String timezone,
            @Value("${cineswift.clock.fixed-instant:}") String fixedInstant) {
        ZoneId zoneId = ZoneId.of(timezone);
        if (fixedInstant != null && !fixedInstant.isBlank()) {
            return Clock.fixed(java.time.Instant.parse(fixedInstant), zoneId);
        }
        return Clock.system(zoneId);
    }
}
