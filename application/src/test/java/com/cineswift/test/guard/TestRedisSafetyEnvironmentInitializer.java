package com.cineswift.test.guard;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

/**
 * Fail-closed test startup initializer that enforces an isolated non-zero Redis logical database
 * so integration tests can never connect to Redis DB 0 (which contains historical baseline keys).
 */
public class TestRedisSafetyEnvironmentInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    static final String REDIS_DATABASE_PROPERTY = "spring.data.redis.database";
    static final int REQUIRED_TEST_REDIS_DATABASE = 1;

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        validateEnvironment(applicationContext.getEnvironment());
    }

    public static void validateEnvironment(Environment environment) {
        String configuredDb = environment.getProperty(REDIS_DATABASE_PROPERTY);
        if (configuredDb == null || configuredDb.isBlank()) {
            throw new IllegalStateException(
                    "Refusing to start test context: '" + REDIS_DATABASE_PROPERTY
                            + "' must be explicitly set to isolated test DB " + REQUIRED_TEST_REDIS_DATABASE
                            + " (must not be omitted or default to Redis DB 0)."
            );
        }

        int databaseIndex;
        try {
            databaseIndex = Integer.parseInt(configuredDb.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalStateException(
                    "Refusing to start test context: '" + REDIS_DATABASE_PROPERTY + "' has invalid non-integer value '"
                            + configuredDb + "'. Expected " + REQUIRED_TEST_REDIS_DATABASE + ".",
                    ex
            );
        }

        if (databaseIndex == 0) {
            throw new IllegalStateException(
                    "Refusing to start test context against Redis DB 0 (historical baseline DB). Configure '"
                            + REDIS_DATABASE_PROPERTY + "=" + REQUIRED_TEST_REDIS_DATABASE + "'."
            );
        }

        if (databaseIndex != REQUIRED_TEST_REDIS_DATABASE) {
            throw new IllegalStateException(
                    "Refusing to start test context against unexpected Redis DB " + databaseIndex
                            + ". Tests must use isolated Redis DB " + REQUIRED_TEST_REDIS_DATABASE + "."
            );
        }
    }
}
