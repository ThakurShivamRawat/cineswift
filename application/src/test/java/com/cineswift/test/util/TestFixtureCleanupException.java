package com.cineswift.test.util;

import lombok.Getter;

import java.util.Collections;
import java.util.Set;

/**
 * Exception thrown when TestFixtureRegistry teardown encounters an unrecoverable SQL or Redis error.
 * Preserves the exact failed stage index, target entity/table name, registered keys, and root cause.
 */
@Getter
public class TestFixtureCleanupException extends RuntimeException {

    private final int stage;
    private final String entityName;
    private final Set<?> registeredKeys;

    public TestFixtureCleanupException(int stage, String entityName, Set<?> registeredKeys, String message, Throwable cause) {
        super(message, cause);
        this.stage = stage;
        this.entityName = entityName;
        this.registeredKeys = registeredKeys != null ? Collections.unmodifiableSet(registeredKeys) : Collections.emptySet();
    }

    public TestFixtureCleanupException(int stage, String entityName, Set<?> registeredKeys, String message) {
        this(stage, entityName, registeredKeys, message, null);
    }

    public TestFixtureCleanupException(String message, Throwable cause) {
        super(message, cause);
        this.stage = -1;
        this.entityName = null;
        this.registeredKeys = Collections.emptySet();
    }
}
