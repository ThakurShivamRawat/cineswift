package com.cineswift.user.internal.schema;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@Order(0)
@RequiredArgsConstructor
@Slf4j
public class UserDatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Verifying and initializing database constraints and partial indexes for user module...");

        // Step 1: Drop legacy global unique constraint/index on user_email if it exists
        dropLegacyUniqueEmailConstraint();

        // Step 2: Ensure user_dob is NOT NULL
        ensureDobNotNull();

        // Step 3: Ensure check constraints for user_role and user_account_status
        ensureCheckConstraint(
                "users",
                "chk_users_role",
                List.of("user_role", "CUSTOMER", "HOST", "ADMIN"),
                "ALTER TABLE users ADD CONSTRAINT chk_users_role CHECK (user_role IN ('CUSTOMER', 'HOST', 'ADMIN'))"
        );

        ensureCheckConstraint(
                "users",
                "chk_users_account_status",
                List.of("user_account_status", "ACTIVE", "DISABLED", "SUSPENDED"),
                "ALTER TABLE users ADD CONSTRAINT chk_users_account_status CHECK (user_account_status IN ('ACTIVE', 'DISABLED', 'SUSPENDED'))"
        );

        // Step 4: Ensure partial unique expression index on normalized active account emails
        ensureNormalizedActiveEmailIndex();

        // Step 5: Ensure users.auth_version column exists, is NOT NULL, and has DEFAULT 0
        ensureAuthVersionColumn();

        log.info("User database constraints, auth_version, and partial unique index successfully verified in PostgreSQL catalog.");
    }

    private void ensureAuthVersionColumn() {
        try {
            jdbcTemplate.execute("ALTER TABLE users ADD COLUMN IF NOT EXISTS auth_version INTEGER DEFAULT 0");
            jdbcTemplate.execute("UPDATE users SET auth_version = 0 WHERE auth_version IS NULL");
            jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN auth_version SET DEFAULT 0");
            jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN auth_version SET NOT NULL");
            log.info("Verified users.auth_version column, DEFAULT 0, and NOT NULL constraint.");
        } catch (Exception ex) {
            log.warn("Could not ensure users.auth_version column: {}", ex.getMessage());
            throw new IllegalStateException("Failed to verify users.auth_version in database", ex);
        }
    }

    private void dropLegacyUniqueEmailConstraint() {
        try {
            jdbcTemplate.execute("ALTER TABLE users DROP CONSTRAINT IF EXISTS uk_users_user_email");
            jdbcTemplate.execute("DROP INDEX IF EXISTS uk_users_user_email");
            log.info("Legacy global unique email constraint/index uk_users_user_email dropped or absent.");
        } catch (Exception ex) {
            log.warn("Could not drop legacy constraint/index uk_users_user_email: {}", ex.getMessage());
        }
    }

    private void ensureDobNotNull() {
        try {
            Integer nullCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE user_dob IS NULL", Integer.class);
            if (nullCount != null && nullCount > 0) {
                log.error("Found {} existing user record(s) with NULL user_dob. Database startup aborted.", nullCount);
                throw new IllegalStateException(
                        "Found " + nullCount + " user(s) with NULL user_dob. Fabricated dates of birth are prohibited.");
            }
            jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN user_dob DROP DEFAULT");
            jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN user_dob SET NOT NULL");
            log.info("Verified NOT NULL constraint and absence of default on users.user_dob.");
        } catch (Exception ex) {
            log.warn("Could not set users.user_dob to NOT NULL: {}", ex.getMessage());
            if (ex instanceof IllegalStateException) {
                throw ex;
            }
        }
    }

    private void ensureNormalizedActiveEmailIndex() {
        dropLegacyUniqueEmailConstraint();

        Map<String, Object> indexMeta = queryIndexMetadata("users", "uk_users_active_email");
        boolean recreate = false;
        if (indexMeta != null) {
            String indexDef = (String) indexMeta.get("indexdef");
            if (indexDef == null || !indexDef.toLowerCase().contains("lower(") || !indexDef.toLowerCase().contains("trim(")) {
                log.info("Existing uk_users_active_email is not an expression index on lower(trim(user_email)). Recreating...");
                jdbcTemplate.execute("DROP INDEX IF EXISTS uk_users_active_email");
                recreate = true;
            }
        } else {
            recreate = true;
        }

        if (recreate) {
            jdbcTemplate.execute("CREATE UNIQUE INDEX uk_users_active_email ON users (lower(trim(user_email))) WHERE (user_account_status = 'ACTIVE')");
            log.info("Created partial unique expression index uk_users_active_email on users (lower(trim(user_email))) WHERE (user_account_status = 'ACTIVE').");
            indexMeta = queryIndexMetadata("users", "uk_users_active_email");
        }

        if (indexMeta == null) {
            throw new IllegalStateException("Failed to verify partial unique index uk_users_active_email in PostgreSQL catalog.");
        }
        log.info("Verified partial unique expression index uk_users_active_email: {}", indexMeta.get("indexdef"));
    }

    private void ensureCheckConstraint(
            String tableName,
            String constraintName,
            List<String> expectedKeywords,
            String alterSql) {

        Map<String, Object> currentCheck = queryCheckMetadata(tableName, constraintName);

        if (currentCheck == null) {
            log.info("Applying missing check constraint: {}", constraintName);
            jdbcTemplate.execute(alterSql);
            currentCheck = queryCheckMetadata(tableName, constraintName);
        }

        if (currentCheck == null) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: check constraint '%s' on '%s' not found after application attempt.",
                    constraintName, tableName));
        }

        Boolean isValidated = (Boolean) currentCheck.get("convalidated");
        String def = (String) currentCheck.get("def");

        if (isValidated == null || !isValidated) {
            throw new IllegalStateException(String.format("Check constraint %s is not validated in PostgreSQL catalog", constraintName));
        }

        if (def == null) {
            throw new IllegalStateException(String.format("Check constraint %s has null definition in PostgreSQL catalog", constraintName));
        }

        if (expectedKeywords != null) {
            String upperDef = def.toUpperCase();
            for (String keyword : expectedKeywords) {
                if (!upperDef.contains(keyword.toUpperCase())) {
                    throw new IllegalStateException(String.format(
                            "Database integrity check failed: check constraint '%s' on '%s' definition '%s' does not contain required keyword '%s'",
                            constraintName, tableName, def, keyword));
                }
            }
        }

        log.info("Verified check constraint {}: definition={}", constraintName, def);
    }

    private Map<String, Object> queryCheckMetadata(String tableName, String constraintName) {
        String query = """
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = ? AND c.conname = ? AND c.contype = 'c'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, tableName, constraintName);
        return results.isEmpty() ? null : results.getFirst();
    }

    private Map<String, Object> queryIndexMetadata(String tableName, String indexName) {
        String query = """
                SELECT indexname, indexdef
                FROM pg_indexes
                WHERE schemaname = current_schema() AND tablename = ? AND indexname = ?
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, tableName, indexName);
        return results.isEmpty() ? null : results.getFirst();
    }
}

