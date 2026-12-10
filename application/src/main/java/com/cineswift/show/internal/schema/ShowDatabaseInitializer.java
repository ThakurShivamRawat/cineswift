package com.cineswift.show.internal.schema;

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
 * Idempotently creates and strictly verifies foreign key constraints on the shows table
 * against the PostgreSQL system catalog (pg_constraint, pg_class, pg_attribute).
 *
 * <p>Fails fast on application startup with {@link IllegalStateException} if any constraint
 * cannot be verified or does not match specification.</p>
 */
@Component
@Order(2)
@RequiredArgsConstructor
@Slf4j
public class ShowDatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Verifying and initializing foreign key constraints and indexes for shows table...");

        // 1. fk_shows_schedule: shows(schedule_id) -> schedules(schedule_id)
        ensureForeignKey(
                "shows",
                "fk_shows_schedule",
                "schedules",
                "schedule_id",
                "schedule_id",
                "ALTER TABLE shows ADD CONSTRAINT fk_shows_schedule " +
                        "FOREIGN KEY (schedule_id) REFERENCES schedules(schedule_id) ON DELETE RESTRICT"
        );

        // 2. fk_shows_movie_release: shows(movie_id, movie_release_id) -> movie_releases(movie_id, movie_release_id)
        ensureForeignKey(
                "shows",
                "fk_shows_movie_release",
                "movie_releases",
                "movie_id,movie_release_id",
                "movie_id,movie_release_id",
                "ALTER TABLE shows ADD CONSTRAINT fk_shows_movie_release " +
                        "FOREIGN KEY (movie_id, movie_release_id) REFERENCES movie_releases(movie_id, movie_release_id) ON DELETE RESTRICT"
        );

        // 3. fk_shows_schedule_movie_release: shows(schedule_id, movie_id, movie_release_id) -> schedule_movie_release(schedule_id, movie_id, movie_release_id)
        ensureForeignKey(
                "shows",
                "fk_shows_schedule_movie_release",
                "schedule_movie_release",
                "schedule_id,movie_id,movie_release_id",
                "schedule_id,movie_id,movie_release_id",
                "ALTER TABLE shows ADD CONSTRAINT fk_shows_schedule_movie_release " +
                        "FOREIGN KEY (schedule_id, movie_id, movie_release_id) REFERENCES schedule_movie_release(schedule_id, movie_id, movie_release_id) ON DELETE RESTRICT"
        );

        // 4. fk_shows_auditorium: shows(auditorium_id) -> auditoriums(auditorium_id)
        ensureForeignKey(
                "shows",
                "fk_shows_auditorium",
                "auditoriums",
                "auditorium_id",
                "auditorium_id",
                "ALTER TABLE shows ADD CONSTRAINT fk_shows_auditorium " +
                        "FOREIGN KEY (auditorium_id) REFERENCES auditoriums(auditorium_id) ON DELETE RESTRICT"
        );

        // 5. fk_shows_projection: shows(projection_id) -> projections(projection_id)
        ensureForeignKey(
                "shows",
                "fk_shows_projection",
                "projections",
                "projection_id",
                "projection_id",
                "ALTER TABLE shows ADD CONSTRAINT fk_shows_projection " +
                        "FOREIGN KEY (projection_id) REFERENCES projections(projection_id) ON DELETE RESTRICT"
        );

        // 6. fk_shows_movie_projection: shows(movie_id, projection_id) -> movie_projection(movie_id, projection_id)
        ensureForeignKey(
                "shows",
                "fk_shows_movie_projection",
                "movie_projection",
                "movie_id,projection_id",
                "movie_id,projection_id",
                "ALTER TABLE shows ADD CONSTRAINT fk_shows_movie_projection " +
                        "FOREIGN KEY (movie_id, projection_id) REFERENCES movie_projection(movie_id, projection_id) ON DELETE RESTRICT"
        );

        // 7. Index for show schedule overlap lookups: (auditorium_id, show_date)
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_shows_auditorium_show_date ON shows(auditorium_id, show_date)");

        log.info("Shows foreign key constraints and indexes successfully verified in PostgreSQL catalog.");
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

        log.info("Verified foreign key {}: {}({}) -> {}({}) [delete_action={}]",
                constraintName, tableName, expectedLocalColumns, expectedForeignTable, expectedForeignColumns, currentFk.get("confdeltype"));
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
                WHERE t.relname = ? AND c.conname = ? AND c.contype = 'f'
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
