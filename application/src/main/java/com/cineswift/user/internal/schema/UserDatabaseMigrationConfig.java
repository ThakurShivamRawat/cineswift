package com.cineswift.user.internal.schema;

import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class UserDatabaseMigrationConfig {

    @Bean
    public static EntityManagerFactoryDependsOnPostProcessor userMigrationEntityManagerFactoryDependsOn() {
        return new EntityManagerFactoryDependsOnPostProcessor(UserPreJpaDatabaseMigrator.class);
    }
}

