package com.cineswift.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
public class SchedulingConfig {

    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(name = "cineswift.scheduling.enabled", havingValue = "true", matchIfMissing = true)
    static class EnableSchedulingConfiguration {
    }

    @Bean
    public TaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(5);
        scheduler.setThreadNamePrefix("cineswift-task-");
        scheduler.initialize();
        return scheduler;
    }
}
