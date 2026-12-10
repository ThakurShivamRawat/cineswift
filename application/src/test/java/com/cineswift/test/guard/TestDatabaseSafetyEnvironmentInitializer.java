package com.cineswift.test.guard;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ApplicationContextInitializer that enforces a strict fail-closed database allowlist
 * for integration tests during Spring application context preparation.
 *
 * <p>Validates the configured {@code spring.datasource.url} before any Spring beans
 * (including DataSource, Pre-JPA Migrators, and EntityManagerFactory) are instantiated.</p>
 */
public class TestDatabaseSafetyEnvironmentInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Logger log = LoggerFactory.getLogger(TestDatabaseSafetyEnvironmentInitializer.class);

    public static final String PERMITTED_DATABASE = "cineswift_test";
    private static final Pattern DB_NAME_PATTERN = Pattern.compile("^jdbc:postgresql://[^/]+/([a-zA-Z0-9_-]+)(?:[;?].*)?$");

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        ConfigurableEnvironment env = applicationContext.getEnvironment();
        String url = env.getProperty("spring.datasource.url");

        if (url == null || url.isBlank()) {
            throw new IllegalStateException(
                    "FATAL SAFETY ABORT: spring.datasource.url is missing in test context! " +
                    "Tests must explicitly configure the dedicated test database '" + PERMITTED_DATABASE + "'."
            );
        }

        String dbName = extractDatabaseName(url);
        if (dbName == null || !PERMITTED_DATABASE.equalsIgnoreCase(dbName)) {
            String sanitizedUrl = sanitizeJdbcUrl(url);
            String errorMsg = String.format(
                    "FATAL SAFETY ABORT: Integration test suite attempted to connect to forbidden database '%s'! " +
                    "Only the dedicated test database '%s' is permitted. Configured URL: %s",
                    dbName != null ? dbName : "UNKNOWN",
                    PERMITTED_DATABASE,
                    sanitizedUrl
            );
            log.error(errorMsg);
            throw new IllegalStateException(errorMsg);
        }

        log.info("TestDatabaseSafetyEnvironmentInitializer: Validated target database '{}' against allowlist.", PERMITTED_DATABASE);
        auditOrphanedSchemas(url, env.getProperty("spring.datasource.username", "postgres"), env.getProperty("spring.datasource.password", "postgres"));
    }

    private void auditOrphanedSchemas(String url, String user, String pass) {
        try (java.sql.Connection conn = java.sql.DriverManager.getConnection(url, user, pass);
             java.sql.Statement stmt = conn.createStatement();
             java.sql.ResultSet rs = stmt.executeQuery(
                     "SELECT schema_name FROM information_schema.schemata " +
                     "WHERE schema_name LIKE 'theatre_mig_%' OR schema_name LIKE 'movie_mig_%'")) {
            java.util.List<String> orphaned = new java.util.ArrayList<>();
            while (rs.next()) {
                orphaned.add(rs.getString("schema_name"));
            }
            if (!orphaned.isEmpty()) {
                for (String s : orphaned) {
                    if (com.cineswift.test.util.IsolatedSchemaSupport.isCurrentlyActive(s)) {
                        continue; // Active in current test execution
                    }
                    log.warn("Detected orphaned test schema from previous crashed run: {}. Cleaning up safely...", s);
                    try (java.sql.Statement dropStmt = conn.createStatement()) {
                        dropStmt.execute("DROP SCHEMA IF EXISTS " + s + " CASCADE");
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Could not audit orphaned test schemas during environment initialization: {}", ex.getMessage());
        }
    }

    public static String extractDatabaseName(String jdbcUrl) {
        if (jdbcUrl == null) {
            return null;
        }
        Matcher matcher = DB_NAME_PATTERN.matcher(jdbcUrl.trim());
        if (matcher.find()) {
            return matcher.group(1).toLowerCase(Locale.ROOT);
        }
        return null;
    }

    public static String sanitizeJdbcUrl(String jdbcUrl) {
        if (jdbcUrl == null) {
            return "";
        }
        return jdbcUrl.replaceAll("(?i)password=[^;&]*", "password=[REDACTED]");
    }
}

