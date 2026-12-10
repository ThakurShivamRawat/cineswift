package com.cineswift.ticket.internal.schema;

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
@Order(5)
@RequiredArgsConstructor
@Slf4j
public class TicketDatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Verifying and initializing database constraints and indexes for ticket module...");

        // Step 1: Create tickets table
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS tickets (
                    ticket_id BIGSERIAL PRIMARY KEY,
                    ticket_number VARCHAR(36) NOT NULL,
                    booking_id BIGINT NOT NULL,
                    user_id BIGINT NOT NULL,
                    show_id BIGINT NOT NULL,
                    status VARCHAR(20) NOT NULL,
                    issued_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                )
                """);

        // Step 2: Unique constraints
        ensureUniqueConstraint(
                "tickets",
                "uk_tickets_number",
                "ticket_number",
                "ALTER TABLE tickets ADD CONSTRAINT uk_tickets_number UNIQUE (ticket_number)"
        );

        ensureUniqueConstraint(
                "tickets",
                "uk_tickets_booking_id",
                "booking_id",
                "ALTER TABLE tickets ADD CONSTRAINT uk_tickets_booking_id UNIQUE (booking_id)"
        );

        // Step 3: Foreign keys
        ensureForeignKey(
                "tickets",
                "fk_tickets_booking",
                "bookings",
                "booking_id",
                "booking_id",
                "ALTER TABLE tickets ADD CONSTRAINT fk_tickets_booking FOREIGN KEY (booking_id) REFERENCES bookings(booking_id) ON DELETE RESTRICT"
        );

        ensureForeignKey(
                "tickets",
                "fk_tickets_user",
                "users",
                "user_id",
                "user_id",
                "ALTER TABLE tickets ADD CONSTRAINT fk_tickets_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE RESTRICT"
        );

        ensureForeignKey(
                "tickets",
                "fk_tickets_show",
                "shows",
                "show_id",
                "show_id",
                "ALTER TABLE tickets ADD CONSTRAINT fk_tickets_show FOREIGN KEY (show_id) REFERENCES shows(show_id) ON DELETE RESTRICT"
        );

        // Step 4: Check constraint
        ensureCheckConstraint(
                "tickets",
                "chk_tickets_status",
                List.of("status", "ACTIVE", "CANCELLED"),
                "ALTER TABLE tickets ADD CONSTRAINT chk_tickets_status CHECK (status IN ('ACTIVE', 'CANCELLED'))"
        );

        // Step 5: Indexes
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_tickets_user_id ON tickets(user_id)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_tickets_show_id ON tickets(show_id)");

        log.info("Ticket module database constraints and table successfully verified in PostgreSQL catalog.");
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

