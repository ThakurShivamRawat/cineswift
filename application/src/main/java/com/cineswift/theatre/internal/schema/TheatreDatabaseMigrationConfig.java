package com.cineswift.theatre.internal.schema;

import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TheatreDatabaseMigrationConfig {

    @Bean
    public static EntityManagerFactoryDependsOnPostProcessor theatreMigrationEntityManagerFactoryDependsOn() {
        return new EntityManagerFactoryDependsOnPostProcessor(TheatrePreJpaDatabaseMigrator.class);
    }
}

