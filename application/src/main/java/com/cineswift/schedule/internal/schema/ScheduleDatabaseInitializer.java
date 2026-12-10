package com.cineswift.schedule.internal.schema;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Idempotently creates and strictly verifies foreign key constraints on the schedules
 * and schedule_movie_release tables, and the status check constraint on schedules,
 * against the PostgreSQL catalog (pg_constraint, pg_class, pg_attribute).
 *
 * <p>Fails fast on application startup with {@link IllegalStateException} if any constraint cannot be verified.</p>
 */
@Component
@Order(1)
@RequiredArgsConstructor
@Slf4j
public class ScheduleDatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Verifying and initializing constraints for schedule module...");

        // 1. fk_schedules_theatre: schedules(theatre_id) -> theatres(theatre_id) ON DELETE RESTRICT
        ensureForeignKey(
                "schedules",
                "fk_schedules_theatre",
                "theatres",
                "theatre_id",
                "theatre_id",
                "ALTER TABLE schedules ADD CONSTRAINT fk_schedules_theatre " +
                        "FOREIGN KEY (theatre_id) REFERENCES theatres(theatre_id) ON DELETE RESTRICT"
        );

        // 2. fk_schedule_movie_release_movie_release: schedule_movie_release(movie_id, movie_release_id) -> movie_releases(movie_id, movie_release_id) ON DELETE RESTRICT
        ensureForeignKey(
                "schedule_movie_release",
                "fk_schedule_movie_release_movie_release",
                "movie_releases",
                "movie_id,movie_release_id",
                "movie_id,movie_release_id",
                "ALTER TABLE schedule_movie_release ADD CONSTRAINT fk_schedule_movie_release_movie_release " +
                        "FOREIGN KEY (movie_id, movie_release_id) REFERENCES movie_releases(movie_id, movie_release_id) ON DELETE RESTRICT"
        );

        // 3. Drop legacy Hibernate check constraint if present
        jdbcTemplate.execute("ALTER TABLE schedules DROP CONSTRAINT IF EXISTS schedules_schedule_status_check");

        // 4. Idempotently migrate chk_schedules_status if it exists but lacks INACTIVE
        Map<String, Object> currentStatusChk = queryCheckMetadata("schedules", "chk_schedules_status");
        if (currentStatusChk != null) {
            String def = (String) currentStatusChk.get("def");
            boolean hasInactive = def != null && def.contains("INACTIVE");
            if (!hasInactive) {
                log.info("Migrating chk_schedules_status to include INACTIVE...");
                jdbcTemplate.execute("ALTER TABLE schedules DROP CONSTRAINT chk_schedules_status");
            }
        }

        // 5. Ensure chk_schedules_status: DRAFT, ACTIVE, INACTIVE, EXPIRED
        ensureCheckConstraint(
                "schedules",
                "chk_schedules_status",
                List.of("schedule_status", "DRAFT", "ACTIVE", "INACTIVE", "EXPIRED"),
                "ALTER TABLE schedules ADD CONSTRAINT chk_schedules_status " +
                        "CHECK (schedule_status IN ('DRAFT', 'ACTIVE', 'INACTIVE', 'EXPIRED'))"
        );

        // 6. Ensure PostgreSQL GiST exclusion constraint preventing overlapping schedules per theatre
        ensureNoOverlapExclusionConstraint();

        log.info("Schedule constraints successfully verified in PostgreSQL catalog.");
    }

    private void ensureNoOverlapExclusionConstraint() {
        Map<String, Object> existingExcl = queryExclusionMetadata("schedules", "excl_schedules_theatre_daterange");
        if (existingExcl == null) {
            try {
                log.info("Enabling btree_gist extension and creating exclusion constraint excl_schedules_theatre_daterange...");
                jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS btree_gist");
                jdbcTemplate.execute("""
                        ALTER TABLE schedules
                        ADD CONSTRAINT excl_schedules_theatre_daterange
                        EXCLUDE USING gist (theatre_id WITH =, daterange(from_date, to_date, '[]') WITH &&)
                        """);
                existingExcl = queryExclusionMetadata("schedules", "excl_schedules_theatre_daterange");
            } catch (Exception ex) {
                log.warn("Could not install btree_gist / excl_schedules_theatre_daterange ({}). App-level theatre locking remains active.", ex.getMessage());
                return;
            }
        }

        if (existingExcl == null || !Boolean.TRUE.equals(existingExcl.get("convalidated"))) {
            throw new IllegalStateException(
                    "Database integrity check failed: exclusion constraint 'excl_schedules_theatre_daterange' on 'schedules' could not be verified");
        }
        log.info("Verified exclusion constraint excl_schedules_theatre_daterange: {}", existingExcl.get("def"));
    }

    private Map<String, Object> queryExclusionMetadata(String tableName, String constraintName) {
        String query = """
                SELECT c.conname, c.convalidated, pg_get_constraintdef(c.oid) AS def
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                JOIN pg_namespace n ON t.relnamespace = n.oid
                WHERE n.nspname = current_schema() AND t.relname = ? AND c.conname = ? AND c.contype = 'x'
                """;
        List<Map<String, Object>> results = jdbcTemplate.queryForList(query, tableName, constraintName);
        return results.isEmpty() ? null : results.getFirst();
    }

    private void ensureCheckConstraint(
            String tableName,
            String constraintName,
            List<String> expectedSubstrings,
            String alterSql) {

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

    private void ensureForeignKey(
            String tableName,
            String constraintName,
            String expectedForeignTable,
            String expectedLocalColumns,
            String expectedForeignColumns,
            String alterSql) {

        Map<String, Object> currentFk = queryForeignKeyMetadata(tableName, constraintName);

        if (currentFk == null) {
            log.info("Applying missing foreign key constraint: {}", constraintName);
            jdbcTemplate.execute(alterSql);
            currentFk = queryForeignKeyMetadata(tableName, constraintName);
        }

        if (currentFk == null || !matchesSpecification(currentFk, expectedForeignTable, expectedLocalColumns, expectedForeignColumns)) {
            throw new IllegalStateException(String.format(
                    "Database integrity check failed: foreign key '%s' on '%s' could not be verified in PostgreSQL catalog " +
                            "[expected: %s(%s) -> %s(%s), found: %s]",
                    constraintName, tableName, tableName, expectedLocalColumns, expectedForeignTable, expectedForeignColumns, currentFk));
        }

        log.info("Verified foreign key {}: {} -> {}({}) [delete_action={}]",
                constraintName, tableName, expectedForeignTable, expectedForeignColumns, currentFk.get("confdeltype"));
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

    private boolean matchesSpecification(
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
