package com.cineswift.movie.internal.schema;

import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class MovieDatabaseMigrationConfig {

    @Bean
    public static EntityManagerFactoryDependsOnPostProcessor movieMigrationEntityManagerFactoryDependsOn() {
        return new EntityManagerFactoryDependsOnPostProcessor(MoviePreJpaDatabaseMigrator.class);
    }
}

