package com.cineswift.payment.internal.schema;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@Order(4)
@RequiredArgsConstructor
@Slf4j
public class PaymentDatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Verifying and initializing database constraints and partial indexes for payment module...");

        // Step 1: Create payments table
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS payments (
                    payment_id BIGSERIAL PRIMARY KEY,
                    booking_id BIGINT NOT NULL,
                    user_id BIGINT NOT NULL,
                    amount NUMERIC(10,2) NOT NULL,
                    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
                    idempotency_key VARCHAR(64) NOT NULL,
                    status VARCHAR(20) NOT NULL,
                    refund_status VARCHAR(20) NOT NULL DEFAULT 'NONE',
                    applied_to_booking BOOLEAN NOT NULL DEFAULT FALSE,
                    gateway_reference VARCHAR(64),
                    failure_reason VARCHAR(255),
                    automatic_refund_attempts INT NOT NULL DEFAULT 0,
                    manual_refund_attempts INT NOT NULL DEFAULT 0,
                    last_refund_attempt_at TIMESTAMPTZ,
                    last_refund_failure_reason VARCHAR(255),
                    last_admin_refund_user_id BIGINT,
                    version BIGINT NOT NULL DEFAULT 0,
                    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                )
                """);

        // Step 1.1: Add refund attempt tracking columns to existing tables
        jdbcTemplate.execute("ALTER TABLE payments ADD COLUMN IF NOT EXISTS automatic_refund_attempts INT NOT NULL DEFAULT 0");
        jdbcTemplate.execute("ALTER TABLE payments ADD COLUMN IF NOT EXISTS manual_refund_attempts INT NOT NULL DEFAULT 0");
        jdbcTemplate.execute("ALTER TABLE payments ADD COLUMN IF NOT EXISTS last_refund_attempt_at TIMESTAMPTZ");
        jdbcTemplate.execute("ALTER TABLE payments ADD COLUMN IF NOT EXISTS last_refund_failure_reason VARCHAR(255)");
        jdbcTemplate.execute("ALTER TABLE payments ADD COLUMN IF NOT EXISTS last_admin_refund_user_id BIGINT");

        // Step 2: Unique constraint on (user_id, idempotency_key)
        ensureUniqueConstraint(
                "payments",
                "uk_payments_user_idempotency",
                "user_id,idempotency_key",
                "ALTER TABLE payments ADD CONSTRAINT uk_payments_user_idempotency UNIQUE (user_id, idempotency_key)"
        );

        // Step 3: Foreign keys
        ensureForeignKey(
                "payments",
                "fk_payments_booking",
                "bookings",
                "booking_id",
                "booking_id",
                "ALTER TABLE payments ADD CONSTRAINT fk_payments_booking FOREIGN KEY (booking_id) REFERENCES bookings(booking_id) ON DELETE RESTRICT"
        );

        ensureForeignKey(
                "payments",
                "fk_payments_user",
                "users",
                "user_id",
                "user_id",
                "ALTER TABLE payments ADD CONSTRAINT fk_payments_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE RESTRICT"
        );

        // Step 4: Check constraints
        ensureCheckConstraint(
                "payments",
                "chk_payments_status",
                List.of("status", "INITIATED", "PENDING", "SUCCEEDED", "FAILED", "EXPIRED"),
                "ALTER TABLE payments ADD CONSTRAINT chk_payments_status CHECK (status IN ('INITIATED', 'PENDING', 'SUCCEEDED', 'FAILED', 'EXPIRED'))"
        );

        ensureCheckConstraint(
                "payments",
                "chk_payments_refund_status",
                List.of("refund_status", "NONE", "REQUIRED", "COMPLETED", "FAILED"),
                "ALTER TABLE payments ADD CONSTRAINT chk_payments_refund_status CHECK (refund_status IN ('NONE', 'REQUIRED', 'COMPLETED', 'FAILED'))"
        );

        ensureCheckConstraint(
                "payments",
                "chk_payments_amount_positive",
                List.of("amount", ">", "0"),
                "ALTER TABLE payments ADD CONSTRAINT chk_payments_amount_positive CHECK (amount > 0)"
        );

        // Step 5: Partial unique indexes
        ensurePartialUniqueIndex(
                "payments",
                "uk_payments_booking_applied",
                "booking_id",
                List.of("applied_to_booking", "true"),
                "CREATE UNIQUE INDEX uk_payments_booking_applied ON payments (booking_id) WHERE (applied_to_booking = TRUE)"
        );

        ensurePartialUniqueIndex(
                "payments",
                "uk_payments_booking_active",
                "booking_id",
                List.of("status", "INITIATED", "PENDING"),
                "CREATE UNIQUE INDEX uk_payments_booking_active ON payments (booking_id) WHERE (status IN ('INITIATED', 'PENDING'))"
        );

        // Step 6: General performance indexes
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_payments_booking_id ON payments(booking_id)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_payments_user_id ON payments(user_id)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_payments_refund_recovery ON payments(refund_status, automatic_refund_attempts, payment_id)");

        log.info("Payment module database constraints, table, and partial indexes successfully verified in PostgreSQL catalog.");
    }

    private void ensureUniqueConstraint(String tableName, String constraintName, String expectedColumns, String alterSql) {
        Map<String, Object> currentUk = queryUniqueMetadata(tableName, constraintName);
        if (currentUk == null) {
            log.info("Applying missing unique constraint: {} on {}", constraintName, tableName);
            jdbcTemplate.execute(alterSql);
            currentUk = queryUniqueMetadata(tableName, constraintName);
        }

        if (currentUk == null) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: unique constraint '%s' on '%s' could not be verified in PostgreSQL catalog",
                    constraintName, tableName));
        }

        String actualCols = (String) currentUk.get("local_columns");
        if (!expectedColumns.equalsIgnoreCase(actualCols)) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: unique constraint '%s' on '%s' has mismatched columns [expected: %s, found: %s]",
                    constraintName, tableName, expectedColumns, actualCols));
        }

        log.info("Verified unique constraint {}: {}({})", constraintName, tableName, actualCols);
    }

    private void ensureForeignKey(
            String tableName,
            String constraintName,
            String expectedForeignTable,
            String expectedLocalColumns,
            String expectedForeignColumns,
            String alterSql) {

        Map<String, Object> currentFk = queryForeignKeyMetadata(tableName, constraintName);
        if (currentFk == null) {
            log.info("Applying missing foreign key constraint: {} on {}", constraintName, tableName);
            jdbcTemplate.execute(alterSql);
            currentFk = queryForeignKeyMetadata(tableName, constraintName);
        }

        if (currentFk == null || !matchesFkSpecification(currentFk, expectedForeignTable, expectedLocalColumns, expectedForeignColumns)) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: foreign key '%s' on '%s' could not be verified in PostgreSQL catalog [expected: %s(%s) -> %s(%s), found: %s]",
                    constraintName, tableName, tableName, expectedLocalColumns, expectedForeignTable, expectedForeignColumns, currentFk));
        }

        log.info("Verified foreign key {}: {}({}) -> {}({}) [delete_action={}]",
                constraintName, tableName, expectedLocalColumns, expectedForeignTable, expectedForeignColumns, currentFk.get("confdeltype"));
    }

    private void ensureCheckConstraint(String tableName, String constraintName, List<String> expectedSubstrings, String alterSql) {
        Map<String, Object> currentChk = queryCheckMetadata(tableName, constraintName);
        if (currentChk == null) {
            log.info("Applying missing check constraint: {} on {}", constraintName, tableName);
            jdbcTemplate.execute(alterSql);
            currentChk = queryCheckMetadata(tableName, constraintName);
        }

        if (currentChk == null) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: check constraint '%s' on '%s' could not be verified in PostgreSQL catalog",
                    constraintName, tableName));
        }

        Boolean convalidated = (Boolean) currentChk.get("convalidated");
        if (!Boolean.TRUE.equals(convalidated)) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: check constraint '%s' on '%s' is not validated in PostgreSQL catalog (convalidated=false)",
                    constraintName, tableName));
        }

        String def = (String) currentChk.get("def");
        if (def == null) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: check constraint '%s' on '%s' has null definition",
                    constraintName, tableName));
        }

        for (String expected : expectedSubstrings) {
            if (!def.toLowerCase().contains(expected.toLowerCase())) {
                throw new IllegalStateException(String.format(
                        "Database integrity check failed: check constraint '%s' on '%s' does not contain expected substring '%s' in definition: %s",
                        constraintName, tableName, expected, def));
            }
        }

        log.info("Verified check constraint {}: {}", constraintName, def);
    }

    private void ensurePartialUniqueIndex(String tableName, String indexName, String expectedColumns, List<String> expectedPredicateKeywords, String createSql) {
        Map<String, Object> currentIndex = queryPartialIndexMetadata(tableName, indexName);
        if (currentIndex == null) {
            log.info("Applying missing partial unique index: {} on {}", indexName, tableName);
            jdbcTemplate.execute(createSql);
            currentIndex = queryPartialIndexMetadata(tableName, indexName);
        }

        if (currentIndex == null) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: partial unique index '%s' on '%s' could not be verified in PostgreSQL catalog",
                    indexName, tableName));
        }

        Boolean isUnique = (Boolean) currentIndex.get("indisunique");
        Boolean isValid = (Boolean) currentIndex.get("indisvalid");
        Boolean isReady = (Boolean) currentIndex.get("indisready");
        String cols = (String) currentIndex.get("indexed_columns");
        String predicate = (String) currentIndex.get("predicate");

        if (!Boolean.TRUE.equals(isUnique) || !Boolean.TRUE.equals(isValid) || !Boolean.TRUE.equals(isReady)) {
            throw new IllegalStateException(String.format(
                    "Index %s is invalid or not unique in PostgreSQL catalog: [unique=%s, valid=%s, ready=%s]",
                    indexName, isUnique, isValid, isReady));
        }

        if (!expectedColumns.equalsIgnoreCase(cols)) {
            throw new IllegalStateException(String.format(
                    "Index %s has mismatched columns: [expected: %s, found: %s]",
                    indexName, expectedColumns, cols));
        }

        if (predicate == null) {
            throw new IllegalStateException(String.format("Index %s has null predicate in PostgreSQL catalog", indexName));
        }

        if (expectedPredicateKeywords != null) {
            String upperPredicate = predicate.toUpperCase();
            for (String keyword : expectedPredicateKeywords) {
                if (!upperPredicate.contains(keyword.toUpperCase())) {
                    throw new IllegalStateException(String.format(
                            "Database integrity check failed: partial unique index '%s' on '%s' predicate '%s' does not contain required keyword '%s'",
                            indexName, tableName, predicate, keyword));
                }
            }
        }

        log.info("Verified partial unique index {}: columns=({}) predicate={}", indexName, cols, predicate);
    }

    private Map<String, Object> queryUniqueMetadata(String tableName, String constraintName) {
        String query = """
                SELECT c.conname,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = c.conrelid AND attnum = ANY(c.conkey)
                           ORDER BY array_position(c.conkey, attnum)
                       ), ',') AS local_columns
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = ? AND c.conname = ? AND c.contype = 'u'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, tableName, constraintName);
        return results.isEmpty() ? null : results.getFirst();
    }

    private Map<String, Object> queryForeignKeyMetadata(String tableName, String constraintName) {
        String query = """
                SELECT c.conname,
                       c.confdeltype::text AS confdeltype,
                       ft.relname AS foreign_table,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = c.conrelid AND attnum = ANY(c.conkey)
                           ORDER BY array_position(c.conkey, attnum)
                       ), ',') AS local_columns,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = c.confrelid AND attnum = ANY(c.confkey)
                           ORDER BY array_position(c.confkey, attnum)
                       ), ',') AS foreign_columns
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_class ft ON c.confrelid = ft.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                JOIN pg_namespace fn ON ft.relnamespace = fn.oid
                WHERE n.nspname = current_schema() AND fn.nspname = current_schema()
                  AND t.relname = ? AND c.conname = ? AND c.contype = 'f'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, tableName, constraintName);
        return results.isEmpty() ? null : results.getFirst();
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

    private Map<String, Object> queryPartialIndexMetadata(String tableName, String indexName) {
        String query = """
                SELECT i.indisunique, i.indisvalid, i.indisready,
                       pg_get_expr(i.indpred, i.indrelid) AS predicate,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = i.indrelid AND attnum = ANY(i.indkey)
                           ORDER BY array_position(i.indkey, attnum)
                       ), ',') AS indexed_columns
                FROM pg_index i
                JOIN pg_class c ON c.oid = i.indexrelid
                JOIN pg_class t ON t.oid = i.indrelid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND c.relname = ? AND t.relname = ?
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, indexName, tableName);
        return results.isEmpty() ? null : results.getFirst();
    }

    private boolean matchesFkSpecification(
            Map<String, Object> fk,
            String expectedForeignTable,
            String expectedLocalColumns,
            String expectedForeignColumns) {

        String foreignTable = (String) fk.get("foreign_table");
        String localCols = (String) fk.get("local_columns");
        String foreignCols = (String) fk.get("foreign_columns");
        String delType = (String) fk.get("confdeltype");

        boolean tableMatches = expectedForeignTable.equalsIgnoreCase(foreignTable);
        boolean localColsMatch = expectedLocalColumns.equalsIgnoreCase(localCols);
        boolean foreignColsMatch = expectedForeignColumns.equalsIgnoreCase(foreignCols);
        boolean restrictiveDelete = "r".equalsIgnoreCase(delType) || "a".equalsIgnoreCase(delType);

        return tableMatches && localColsMatch && foreignColsMatch && restrictiveDelete;
    }
}

