package com.cineswift.theatre.internal.schema;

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
public class TheatreDatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Verifying PostgreSQL catalog constraints for theatre hierarchy status columns (three-state model)...");

        ensureCheckConstraint(
                "theatres",
                "chk_theatres_status",
                List.of("theatre_status", "ACTIVE", "INACTIVE", "DELETED"),
                "ALTER TABLE theatres ADD CONSTRAINT chk_theatres_status CHECK (theatre_status IN ('ACTIVE', 'INACTIVE', 'DELETED'))"
        );

        ensureCheckConstraint(
                "auditoriums",
                "chk_auditoriums_status",
                List.of("auditorium_status", "ACTIVE", "INACTIVE", "DELETED"),
                "ALTER TABLE auditoriums ADD CONSTRAINT chk_auditoriums_status CHECK (auditorium_status IN ('ACTIVE', 'INACTIVE', 'DELETED'))"
        );

        ensureCheckConstraint(
                "sections",
                "chk_sections_status",
                List.of("section_status", "ACTIVE", "INACTIVE", "DELETED"),
                "ALTER TABLE sections ADD CONSTRAINT chk_sections_status CHECK (section_status IN ('ACTIVE', 'INACTIVE', 'DELETED'))"
        );

        ensureCheckConstraint(
                "seats",
                "chk_seats_status",
                List.of("seat_status", "ACTIVE", "INACTIVE", "DELETED"),
                "ALTER TABLE seats ADD CONSTRAINT chk_seats_status CHECK (seat_status IN ('ACTIVE', 'INACTIVE', 'DELETED'))"
        );

        ensureUniqueConstraint(
                "sections",
                "uk_sections_section_auditorium",
                List.of("section_id", "auditorium_id"),
                "ALTER TABLE sections ADD CONSTRAINT uk_sections_section_auditorium UNIQUE (section_id, auditorium_id)"
        );

        ensureForeignKey(
                "seats",
                "fk_seats_section_auditorium",
                List.of("section_id", "auditorium_id"),
                "ALTER TABLE seats ADD CONSTRAINT fk_seats_section_auditorium FOREIGN KEY (section_id, auditorium_id) REFERENCES sections (section_id, auditorium_id)"
        );

        ensurePartialUniqueIndex(
                "seats",
                "uk_seats_auditorium_grid",
                List.of("unique", "auditorium_id", "grid_row", "grid_col", "deleted"),
                "CREATE UNIQUE INDEX IF NOT EXISTS uk_seats_auditorium_grid ON seats (auditorium_id, grid_row, grid_col) WHERE seat_status != 'DELETED'"
        );

        ensurePartialUniqueIndex(
                "seats",
                "uk_seats_section_row_position",
                List.of("unique", "section_id", "btrim", "row_name", "seat_position", "deleted"),
                "CREATE UNIQUE INDEX IF NOT EXISTS uk_seats_section_row_position ON seats (section_id, btrim(row_name), seat_position) WHERE seat_status != 'DELETED'"
        );

        log.info("Theatre hierarchy check constraints, unique constraints, and partial indexes successfully verified in PostgreSQL catalog.");
    }

    private void ensureUniqueConstraint(String tableName, String constraintName, List<String> requiredTokens, String ddl) {
        String sql = """
                SELECT c.conname AS name, pg_get_constraintdef(c.oid) AS definition
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                WHERE t.relname = ? AND c.conname = ? AND c.contype = 'u'
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, tableName, constraintName);
        if (rows.isEmpty() && ddl != null && !ddl.isBlank()) {
            log.info("Unique constraint {} not found on table {}. Executing DDL: {}", constraintName, tableName, ddl);
            jdbcTemplate.execute(ddl);
            rows = jdbcTemplate.queryForList(sql, tableName, constraintName);
        }
        if (rows.isEmpty()) {
            throw new IllegalStateException(String.format(
                    "Database startup aborted: UNIQUE constraint %s could not be verified on table %s",
                    constraintName, tableName));
        }
        String def = ((String) rows.get(0).get("definition")).toLowerCase(java.util.Locale.ROOT);
        for (String token : requiredTokens) {
            if (!def.contains(token.toLowerCase(java.util.Locale.ROOT))) {
                throw new IllegalStateException(String.format(
                        "Database startup aborted: UNIQUE constraint %s on %s missing required column token '%s'",
                        constraintName, tableName, token));
            }
        }
        log.info("Verified UNIQUE constraint {} on table {}.", constraintName, tableName);
    }

    private void ensureForeignKey(String tableName, String constraintName, List<String> requiredTokens, String ddl) {
        String sql = """
                SELECT c.conname AS name, pg_get_constraintdef(c.oid) AS definition
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                WHERE t.relname = ? AND c.conname = ? AND c.contype = 'f'
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, tableName, constraintName);
        if (rows.isEmpty() && ddl != null && !ddl.isBlank()) {
            log.info("Foreign key {} not found on table {}. Executing DDL: {}", constraintName, tableName, ddl);
            jdbcTemplate.execute(ddl);
            rows = jdbcTemplate.queryForList(sql, tableName, constraintName);
        }
        if (rows.isEmpty()) {
            throw new IllegalStateException(String.format(
                    "Database startup aborted: Foreign key %s could not be verified on table %s",
                    constraintName, tableName));
        }
        String def = ((String) rows.get(0).get("definition")).toLowerCase(java.util.Locale.ROOT);
        for (String token : requiredTokens) {
            if (!def.contains(token.toLowerCase(java.util.Locale.ROOT))) {
                throw new IllegalStateException(String.format(
                        "Database startup aborted: Foreign key %s on %s missing required column token '%s'",
                        constraintName, tableName, token));
            }
        }
        log.info("Verified Foreign key {} on table {}.", constraintName, tableName);
    }

    private void ensurePartialUniqueIndex(String tableName, String indexName, List<String> requiredTokens, String ddl) {
        String sql = "SELECT indexname, indexdef FROM pg_indexes WHERE tablename = ? AND indexname = ?";
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, tableName, indexName);
        if (rows.isEmpty()) {
            log.info("Index {} not found on table {}. Executing DDL: {}", indexName, tableName, ddl);
            jdbcTemplate.execute(ddl);
            rows = jdbcTemplate.queryForList(sql, tableName, indexName);
        }

        if (rows.isEmpty()) {
            throw new IllegalStateException(String.format(
                    "Database startup aborted: Index %s could not be verified on table %s",
                    indexName, tableName));
        }

        String definition = (String) rows.get(0).get("indexdef");
        if (definition != null) {
            String lowerDef = definition.toLowerCase(java.util.Locale.ROOT);
            for (String token : requiredTokens) {
                if (!lowerDef.contains(token.toLowerCase(java.util.Locale.ROOT))) {
                    throw new IllegalStateException(String.format(
                            "Database startup aborted: Partial index %s on %s definition '%s' missing required token/predicate '%s'",
                            indexName, tableName, definition, token));
                }
            }
        }
        log.info("Verified partial unique index {} on table {} (definition: {}).", indexName, tableName, definition);
    }

    private void ensureCheckConstraint(String tableName, String constraintName, List<String> requiredTokens, String ddl) {
        Map<String, Object> meta = queryCheckConstraintMetadata(tableName, constraintName);
        if (meta == null) {
            log.info("Constraint {} not found on table {}. Executing DDL: {}", constraintName, tableName, ddl);
            jdbcTemplate.execute(ddl);
            meta = queryCheckConstraintMetadata(tableName, constraintName);
        }

        if (meta == null) {
            throw new IllegalStateException(String.format(
                    "Database startup aborted: CHECK constraint %s could not be verified on table %s",
                    constraintName, tableName));
        }

        String definition = (String) meta.get("definition");
        if (definition != null) {
            String lowerDef = definition.toLowerCase();
            for (String token : requiredTokens) {
                if (!lowerDef.contains(token.toLowerCase())) {
                    throw new IllegalStateException(String.format(
                            "Database startup aborted: CHECK constraint %s on %s definition '%s' missing required token '%s'",
                            constraintName, tableName, definition, token));
                }
            }
        }
        log.info("Verified CHECK constraint {} on table {} (definition: {}).", constraintName, tableName, definition);
    }

    private Map<String, Object> queryCheckConstraintMetadata(String tableName, String constraintName) {
        String sql = """
                SELECT c.conname AS name, pg_get_constraintdef(c.oid) AS definition
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                WHERE t.relname = ? AND (c.conname = ? OR c.conname = ? || '_check' OR c.conname = ? || '_' || ? || '_status_check') AND c.contype = 'c'
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, tableName, constraintName, tableName, tableName, tableName.substring(0, tableName.length() - 1));
        return rows.isEmpty() ? null : rows.get(0);
    }
}
