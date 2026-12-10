package com.cineswift.test.guard;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.PriorityOrdered;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

/**
 * High-priority BeanPostProcessor that validates the physical PostgreSQL catalog
 * of any {@link DataSource} created in the test context.
 *
 * <p>Implements {@link PriorityOrdered} with {@code HIGHEST_PRECEDENCE} to ensure
 * execution before any pre-JPA migrator, initializers, or EntityManagerFactory can acquire connections.</p>
 */
@Component
public class TestDatabaseSafetyGuard implements BeanPostProcessor, PriorityOrdered {

    private static final Logger log = LoggerFactory.getLogger(TestDatabaseSafetyGuard.class);
    public static final String PERMITTED_DATABASE = "cineswift_test";

    @Override
    public int getOrder() {
        return PriorityOrdered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof DataSource dataSource) {
            validatePhysicalDataSource(dataSource, beanName);
        }
        return bean;
    }

    public void validatePhysicalDataSource(DataSource dataSource, String beanName) {
        try (Connection conn = dataSource.getConnection()) {
            String catalog = conn.getCatalog();
            if (catalog == null || !PERMITTED_DATABASE.equalsIgnoreCase(catalog.trim())) {
                String errorMsg = String.format(
                        "FATAL SAFETY ABORT: Physical DataSource '%s' connected to forbidden database '%s'! " +
                        "Integration tests must strictly and exclusively connect to '%s'. Aborting context.",
                        beanName,
                        catalog != null ? catalog : "UNKNOWN",
                        PERMITTED_DATABASE
                );
                log.error(errorMsg);
                throw new IllegalStateException(errorMsg);
            }
            log.info("TestDatabaseSafetyGuard: Verified physical DataSource '{}' connected to permitted test catalog '{}'.",
                    beanName, catalog);
        } catch (SQLException e) {
            throw new IllegalStateException("FATAL SAFETY ABORT: Failed to verify physical database identity via DataSource: " + e.getMessage(), e);
        }
    }
}

