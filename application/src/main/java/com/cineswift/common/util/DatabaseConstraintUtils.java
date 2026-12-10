package com.cineswift.common.util;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;

import java.lang.reflect.Method;
import java.sql.SQLException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Utility helper to reliably inspect and match database constraint violation names
 * from Spring Data / Hibernate / JDBC exception cause chains.
 *
 * <p>Contains ZERO compile-time dependencies on vendor drivers (e.g. {@code org.postgresql.util.PSQLException})
 * because vendor drivers are runtime-scoped.</p>
 */
@Slf4j
public final class DatabaseConstraintUtils {

    private static final Pattern CONSTRAINT_PATTERN = Pattern.compile(
            "(?:constraint|violates [a-z0-9_ ]*constraint) [\"'\\[]?([a-zA-Z0-9_]+)[\"'\\]]?",
            Pattern.CASE_INSENSITIVE
    );

    private DatabaseConstraintUtils() {
    }

    /**
     * Checks whether the given exception (or any of its causes) was caused by a database constraint
     * matching any of the specified target constraint names.
     *
     * @param throwable the root or wrapped exception
     * @param targetConstraintNames one or more target constraint names to match (case-insensitive)
     * @return true if an extracted constraint name matches any of the target constraint names
     */
    public static boolean isConstraintViolation(Throwable throwable, String... targetConstraintNames) {
        if (throwable == null || targetConstraintNames == null || targetConstraintNames.length == 0) {
            return false;
        }

        Set<String> normalizedTargets = new HashSet<>();
        for (String target : targetConstraintNames) {
            if (target != null && !target.isBlank()) {
                normalizedTargets.add(cleanConstraintName(target).toLowerCase(Locale.ROOT));
            }
        }

        if (normalizedTargets.isEmpty()) {
            return false;
        }

        Set<String> candidates = extractConstraintCandidates(throwable);
        for (String candidate : candidates) {
            String normalizedCandidate = cleanConstraintName(candidate).toLowerCase(Locale.ROOT);
            if (normalizedTargets.contains(normalizedCandidate)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Extracts all identifiable constraint name candidates from the throwable cause chain.
     *
     * @param throwable the root or wrapped exception
     * @return set of candidate constraint names
     */
    public static Set<String> extractConstraintCandidates(Throwable throwable) {
        if (throwable == null) {
            return Collections.emptySet();
        }

        Set<String> candidates = new HashSet<>();
        Throwable current = throwable;

        while (current != null) {
            // 1. Inspect Hibernate ConstraintViolationException
            if (current instanceof ConstraintViolationException cve) {
                String constraintName = cve.getConstraintName();
                if (constraintName != null && !constraintName.isBlank()) {
                    candidates.add(cleanConstraintName(constraintName));
                }
            }

            // 2. Safely inspect PostgreSQL ServerErrorMessage via reflection (zero compile-time import)
            String pgConstraint = extractPgConstraintViaReflection(current);
            if (pgConstraint != null && !pgConstraint.isBlank()) {
                candidates.add(cleanConstraintName(pgConstraint));
            }

            // 3. Inspect SQLException message / generic message patterns
            String message = current.getMessage();
            if (message != null && !message.isBlank()) {
                Matcher matcher = CONSTRAINT_PATTERN.matcher(message);
                while (matcher.find()) {
                    String matchedName = matcher.group(1);
                    if (matchedName != null && !matchedName.isBlank()) {
                        candidates.add(cleanConstraintName(matchedName));
                    }
                }
            }

            current = current.getCause();
        }

        return candidates;
    }

    private static String extractPgConstraintViaReflection(Throwable throwable) {
        try {
            Method getServerErrorMessageMethod = throwable.getClass().getMethod("getServerErrorMessage");
            Object serverErrorMessage = getServerErrorMessageMethod.invoke(throwable);
            if (serverErrorMessage != null) {
                Method getConstraintMethod = serverErrorMessage.getClass().getMethod("getConstraint");
                Object constraint = getConstraintMethod.invoke(serverErrorMessage);
                if (constraint instanceof String constraintStr && !constraintStr.isBlank()) {
                    return constraintStr.trim();
                }
            }
        } catch (ReflectiveOperationException | SecurityException ignored) {
            // Not a PostgreSQL exception or method inaccessible
        }
        return null;
    }

    private static String cleanConstraintName(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        // Remove surrounding quotes or brackets if present
        if ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'"))) {
            s = s.substring(1, s.length() - 1).trim();
        }
        if (s.startsWith("[") && s.endsWith("]")) {
            s = s.substring(1, s.length() - 1).trim();
        }
        // If schema-qualified (e.g. public.uk_projections_projection_name), keep only the constraint name
        if (s.contains(".")) {
            s = s.substring(s.lastIndexOf('.') + 1);
        }
        return s;
    }
}
