package com.cineswift.show.internal.schema;

import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ShowDatabaseMigrationConfig {

    @Bean
    public static EntityManagerFactoryDependsOnPostProcessor showMigrationEntityManagerFactoryDependsOn() {
        return new EntityManagerFactoryDependsOnPostProcessor(ShowPreJpaDatabaseMigrator.class);
    }
}
