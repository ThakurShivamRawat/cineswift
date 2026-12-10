package com.cineswift.test.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListener;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;

public class IsolatedSchemaSupport {

    private static final Logger log = LoggerFactory.getLogger(IsolatedSchemaSupport.class);

    private static final java.util.Set<String> ACTIVE_SCHEMAS = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    public static boolean isCurrentlyActive(String schemaName) {
        return schemaName != null && ACTIVE_SCHEMAS.contains(schemaName);
    }

    private static final String DB_URL = "jdbc:postgresql://localhost:5432/cineswift_test";
    private static final String DB_USER = System.getenv("DB_USERNAME") != null ? System.getenv("DB_USERNAME") : "postgres";
    private static final String DB_PASS = System.getenv("DB_PASSWORD") != null ? System.getenv("DB_PASSWORD") : "postgres";

    public static void provisionSchema(String schemaName, List<String> tables) {
        log.info("Provisioning isolated test schema: {}", schemaName);
        ACTIVE_SCHEMAS.add(schemaName);
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
             Statement stmt = conn.createStatement()) {

            stmt.execute("CREATE SCHEMA IF NOT EXISTS " + schemaName);
            for (String table : tables) {
                stmt.execute("CREATE TABLE " + schemaName + "." + table + " (LIKE public." + table + " INCLUDING ALL)");
                if ("certificates".equals(table)) {
                    stmt.execute("ALTER INDEX " + schemaName + ".certificates_lower_idx RENAME TO uk_certificates_normalized_symbol");
                } else if ("genres".equals(table)) {
                    stmt.execute("ALTER INDEX " + schemaName + ".genres_lower_idx RENAME TO uk_genres_normalized_name");
                } else if ("languages".equals(table)) {
                    stmt.execute("ALTER INDEX " + schemaName + ".languages_lower_idx RENAME TO uk_languages_normalized_name");
                } else if ("projections".equals(table)) {
                    stmt.execute("ALTER INDEX " + schemaName + ".projections_lower_idx RENAME TO uk_projections_normalized_name");
                } else if ("seats".equals(table)) {
                    stmt.execute("ALTER INDEX IF EXISTS " + schemaName + ".seats_section_id_btrim_seat_position_idx RENAME TO uk_seats_section_row_position");
                    stmt.execute("ALTER INDEX IF EXISTS " + schemaName + ".seats_auditorium_id_grid_row_grid_col_idx RENAME TO uk_seats_auditorium_grid");
                }
            }
            log.info("Successfully provisioned {} cloned tables into schema {}", tables.size(), schemaName);
        } catch (Exception ex) {
            log.error("Failed to provision isolated test schema {}", schemaName, ex);
            throw new RuntimeException("Failed to provision isolated test schema: " + schemaName, ex);
        }

        // Register safety shutdown hook
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                dropSchema(schemaName);
            } catch (Exception ignored) {
            }
        }));
    }

    public static void dropSchema(String schemaName) {
        if (schemaName == null || schemaName.isBlank() || "public".equalsIgnoreCase(schemaName)) {
            return;
        }
        ACTIVE_SCHEMAS.remove(schemaName);
        log.info("Dropping isolated test schema: {}", schemaName);
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
             Statement stmt = conn.createStatement()) {

            stmt.execute("DROP SCHEMA IF EXISTS " + schemaName + " CASCADE");
            log.info("Successfully dropped isolated test schema: {}", schemaName);
        } catch (Exception ex) {
            log.warn("Could not drop isolated test schema {}: {}", schemaName, ex.getMessage());
        }
    }

    public static class CleanupListener implements TestExecutionListener, Ordered {
        @Override
        public int getOrder() {
            return Ordered.HIGHEST_PRECEDENCE;
        }

        @Override
        public void afterTestClass(TestContext testContext) {
            Field field = ReflectionUtils.findField(testContext.getTestClass(), "ISOLATED_SCHEMA");
            if (field != null) {
                ReflectionUtils.makeAccessible(field);
                try {
                    String schemaName = (String) field.get(null);
                    dropSchema(schemaName);
                } catch (Exception ex) {
                    log.error("Failed to retrieve ISOLATED_SCHEMA field from {}", testContext.getTestClass(), ex);
                }
            }
        }
    }
}
