package com.cineswift.config;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/**
 * Validates mandatory non-default production credentials early during Spring context
 * preparation, before DataSource or admin bootstrap beans initialize.
 *
 * <p>JWT secret validation remains centralized in {@link JwtConfig}.</p>
 */
public class ProductionSecurityEnvironmentInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Set<String> FORBIDDEN_DB_USERNAMES = Set.of("postgres");
    private static final Set<String> FORBIDDEN_PASSWORDS = Set.of(
            "postgres", "password", "changeme", "admin", "changeme123!", "adminsecret123!"
    );
    private static final Set<String> FORBIDDEN_ADMIN_EMAILS = Set.of(
            "admin@cineswift.com", "demo@cineswift.com", "disabled@cineswift.com", "suspended@cineswift.com"
    );

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        validate(applicationContext.getEnvironment());
    }

    public void validate(ConfigurableEnvironment environment) {
        validateDockerSafety(environment);
        validateProductionSecurity(environment);
    }

    private void validateDockerSafety(ConfigurableEnvironment environment) {
        boolean isDocker = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("docker"));
        if (!isDocker) {
            return;
        }

        String datasourceUrl = environment.getProperty("spring.datasource.url");
        if (datasourceUrl != null) {
            String normalizedUrl = datasourceUrl.toLowerCase(Locale.ROOT);
            if (normalizedUrl.endsWith("/cineswift") || normalizedUrl.contains("/cineswift?")
                    || normalizedUrl.contains("/cineswift_test")) {
                throw new IllegalStateException(
                        "FATAL SAFETY ABORT: Docker environment must strictly connect to isolated database 'cineswift_docker', but 'spring.datasource.url' resolved to: "
                                + datasourceUrl);
            }
        }
    }

    private void validateProductionSecurity(ConfigurableEnvironment environment) {
        boolean isProd = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> p.equalsIgnoreCase("prod") || p.equalsIgnoreCase("production"));
        if (!isProd) {
            return;
        }

        String dbUsername = trimToNull(environment.getProperty("spring.datasource.username"));
        if (dbUsername == null || FORBIDDEN_DB_USERNAMES.contains(dbUsername.toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException(
                    "FATAL: Production startup aborted — 'spring.datasource.username' (DB_USERNAME) must be explicitly configured with a non-default database user.");
        }

        String dbPassword = trimToNull(environment.getProperty("spring.datasource.password"));
        if (dbPassword == null
                || dbPassword.length() < 8
                || FORBIDDEN_PASSWORDS.contains(dbPassword.toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException(
                    "FATAL: Production startup aborted — 'spring.datasource.password' (DB_PASSWORD) must be explicitly configured with a strong, non-default password (at least 8 characters).");
        }

        String adminEmail = trimToNull(environment.getProperty("cineswift.admin.email"));
        if (adminEmail == null
                || !adminEmail.contains("@")
                || FORBIDDEN_ADMIN_EMAILS.contains(adminEmail.toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException(
                    "FATAL: Production startup aborted — 'cineswift.admin.email' (CINESWIFT_ADMIN_EMAIL) must be explicitly configured with a valid non-default administrator email.");
        }

        String adminPassword = trimToNull(environment.getProperty("cineswift.admin.password"));
        if (adminPassword == null
                || adminPassword.length() < 12
                || FORBIDDEN_PASSWORDS.contains(adminPassword.toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException(
                    "FATAL: Production startup aborted — 'cineswift.admin.password' (CINESWIFT_ADMIN_PASSWORD) must be explicitly configured with a strong, non-default password (at least 12 characters).");
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
