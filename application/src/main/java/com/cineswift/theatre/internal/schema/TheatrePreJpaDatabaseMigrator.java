package com.cineswift.theatre.internal.schema;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

@Component("theatrePreJpaDatabaseMigrator")
@RequiredArgsConstructor
@Slf4j
public class TheatrePreJpaDatabaseMigrator implements InitializingBean {

    private final DataSource dataSource;

    @Override
    public void afterPropertiesSet() throws Exception {
        log.info("Executing Pre-JPA database migration for theatre hierarchy status columns (Spring Boot 4.1.1)...");
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            // Classify Theatre hierarchy schema state across all 4 dependent tables
            java.util.Set<String> requiredTables = java.util.Set.of("theatres", "auditoriums", "sections", "seats");
            java.util.Set<String> existingTables = new java.util.HashSet<>();
            try (var rs = stmt.executeQuery(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = current_schema() AND table_name IN ('theatres', 'auditoriums', 'sections', 'seats')")) {
                while (rs.next()) {
                    existingTables.add(rs.getString("table_name").toLowerCase(java.util.Locale.ROOT));
                }
            }

            if (existingTables.isEmpty()) {
                // Case A: Fresh database - all 4 theatre hierarchy tables are absent. Let JPA create schema cleanly.
                log.info("Fresh database detected (all theatre hierarchy tables absent). Skipping Pre-JPA migration.");
                return;
            }

            if (existingTables.size() < requiredTables.size()) {
                // Case C: Partially initialized database - some tables exist, some are missing. Fail fast and safely.
                java.util.Set<String> missingTables = new java.util.TreeSet<>(requiredTables);
                missingTables.removeAll(existingTables);
                String errorMsg = String.format(
                        "Database migration aborted: Inconsistent/partially initialized theatre schema detected! " +
                        "Found tables: %s, missing required tables: %s. Aborting startup to prevent schema corruption.",
                        new java.util.TreeSet<>(existingTables), missingTables);
                log.error(errorMsg);
                throw new IllegalStateException(errorMsg);
            }

            // Case B: Existing initialized database - all 4 tables exist. Proceed with migration.
            log.info("Existing theatre hierarchy schema detected (all tables present: {}). Executing Pre-JPA migration...", existingTables);

            // Safety cleanup: If auditorium_id is missing from seats (e.g. legacy test setup), drop trigger referencing it
            stmt.execute("""
                DO $$
                BEGIN
                    IF NOT EXISTS (
                        SELECT 1 FROM information_schema.columns 
                        WHERE table_name = 'seats' AND column_name = 'auditorium_id'
                    ) THEN
                        DROP TRIGGER IF EXISTS trg_seats_auditorium_id ON seats;
                    END IF;
                END $$;
            """);

            // 1. Add missing status columns as nullable and without a default
            stmt.execute("ALTER TABLE auditoriums ADD COLUMN IF NOT EXISTS auditorium_status VARCHAR(20)");
            stmt.execute("ALTER TABLE sections ADD COLUMN IF NOT EXISTS section_status VARCHAR(20)");
            stmt.execute("ALTER TABLE seats ADD COLUMN IF NOT EXISTS seat_status VARCHAR(20)");

            // 2. Backfill auditorium_status from parent theatre's status
            stmt.execute("""
                UPDATE auditoriums a
                SET auditorium_status = t.theatre_status
                FROM theatres t
                WHERE a.theatre_id = t.theatre_id
                  AND (a.auditorium_status IS NULL OR a.auditorium_status = '')
            """);

            // 3. Backfill section_status from parent auditorium's status
            stmt.execute("""
                UPDATE sections s
                SET section_status = a.auditorium_status
                FROM auditoriums a
                WHERE s.auditorium_id = a.auditorium_id
                  AND (s.section_status IS NULL OR s.section_status = '')
            """);

            // 4. Backfill seat_status from parent section's status
            stmt.execute("""
                UPDATE seats st
                SET seat_status = s.section_status
                FROM sections s
                WHERE st.section_id = s.section_id
                  AND (st.seat_status IS NULL OR st.seat_status = '')
            """);

            // 5. Use a fallback to 'ACTIVE' only where an appropriate parent value genuinely cannot be obtained
            // (e.g. historical orphaned records with broken foreign keys or missing parent status records)
            stmt.execute("UPDATE auditoriums SET auditorium_status = 'ACTIVE' WHERE auditorium_status IS NULL OR auditorium_status = ''");
            stmt.execute("UPDATE sections SET section_status = 'ACTIVE' WHERE section_status IS NULL OR section_status = ''");
            stmt.execute("UPDATE seats SET seat_status = 'ACTIVE' WHERE seat_status IS NULL OR seat_status = ''");

            // 6. Safe Data-Repair Step: Enforce hierarchy invariants top-down (Theatre -> Auditorium -> Section -> Seat)
            // A. DELETED Theatre cascades DELETED to all non-deleted auditoriums
            stmt.execute("""
                UPDATE auditoriums a
                SET auditorium_status = 'DELETED'
                FROM theatres t
                WHERE a.theatre_id = t.theatre_id
                  AND t.theatre_status = 'DELETED'
                  AND a.auditorium_status != 'DELETED'
            """);

            // B. INACTIVE Theatre cascades INACTIVE to still-ACTIVE auditoriums (preserves DELETED)
            stmt.execute("""
                UPDATE auditoriums a
                SET auditorium_status = 'INACTIVE'
                FROM theatres t
                WHERE a.theatre_id = t.theatre_id
                  AND t.theatre_status = 'INACTIVE'
                  AND a.auditorium_status = 'ACTIVE'
            """);

            // C. DELETED Auditorium cascades DELETED to all non-deleted sections
            stmt.execute("""
                UPDATE sections s
                SET section_status = 'DELETED'
                FROM auditoriums a
                WHERE s.auditorium_id = a.auditorium_id
                  AND a.auditorium_status = 'DELETED'
                  AND s.section_status != 'DELETED'
            """);

            // D. INACTIVE Auditorium cascades INACTIVE to still-ACTIVE sections (preserves DELETED)
            stmt.execute("""
                UPDATE sections s
                SET section_status = 'INACTIVE'
                FROM auditoriums a
                WHERE s.auditorium_id = a.auditorium_id
                  AND a.auditorium_status = 'INACTIVE'
                  AND s.section_status = 'ACTIVE'
            """);

            // E. DELETED Section cascades DELETED to all non-deleted seats
            stmt.execute("""
                UPDATE seats st
                SET seat_status = 'DELETED'
                FROM sections s
                WHERE st.section_id = s.section_id
                  AND s.section_status = 'DELETED'
                  AND st.seat_status != 'DELETED'
            """);

            // F. INACTIVE Section cascades INACTIVE to still-ACTIVE seats (preserves DELETED)
            stmt.execute("""
                UPDATE seats st
                SET seat_status = 'INACTIVE'
                FROM sections s
                WHERE st.section_id = s.section_id
                  AND s.section_status = 'INACTIVE'
                  AND st.seat_status = 'ACTIVE'
            """);

            // 7. Apply NOT NULL constraints
            stmt.execute("ALTER TABLE auditoriums ALTER COLUMN auditorium_status SET NOT NULL");
            stmt.execute("ALTER TABLE sections ALTER COLUMN section_status SET NOT NULL");
            stmt.execute("ALTER TABLE seats ALTER COLUMN seat_status SET NOT NULL");

            // 8. Apply the ACTIVE database default for future inserts
            stmt.execute("ALTER TABLE auditoriums ALTER COLUMN auditorium_status SET DEFAULT 'ACTIVE'");
            stmt.execute("ALTER TABLE sections ALTER COLUMN section_status SET DEFAULT 'ACTIVE'");
            stmt.execute("ALTER TABLE seats ALTER COLUMN seat_status SET DEFAULT 'ACTIVE'");

            // 9. Verify and update allowed-value CHECK constraints for ACTIVE, INACTIVE, and DELETED
            stmt.execute("""
                DO $$
                BEGIN
                    -- Theatres constraint
                    IF EXISTS (
                        SELECT 1 FROM pg_constraint c
                        WHERE c.conrelid = 'theatres'::regclass AND (c.conname = 'chk_theatres_status' OR c.conname = 'theatres_theatre_status_check')
                          AND pg_get_constraintdef(c.oid) NOT LIKE '%DELETED%'
                    ) THEN
                        ALTER TABLE theatres DROP CONSTRAINT IF EXISTS chk_theatres_status;
                        ALTER TABLE theatres DROP CONSTRAINT IF EXISTS theatres_theatre_status_check;
                    END IF;
                    IF NOT EXISTS (
                        SELECT 1 FROM pg_constraint c
                        WHERE c.conrelid = 'theatres'::regclass AND (c.conname = 'chk_theatres_status' OR c.conname = 'theatres_theatre_status_check')
                    ) THEN
                        ALTER TABLE theatres ADD CONSTRAINT chk_theatres_status CHECK (theatre_status IN ('ACTIVE', 'INACTIVE', 'DELETED'));
                    END IF;

                    -- Auditoriums constraint
                    IF EXISTS (
                        SELECT 1 FROM pg_constraint c
                        WHERE c.conrelid = 'auditoriums'::regclass AND (c.conname = 'chk_auditoriums_status' OR c.conname = 'auditoriums_auditorium_status_check')
                          AND pg_get_constraintdef(c.oid) NOT LIKE '%DELETED%'
                    ) THEN
                        ALTER TABLE auditoriums DROP CONSTRAINT IF EXISTS chk_auditoriums_status;
                        ALTER TABLE auditoriums DROP CONSTRAINT IF EXISTS auditoriums_auditorium_status_check;
                    END IF;
                    IF NOT EXISTS (
                        SELECT 1 FROM pg_constraint c
                        WHERE c.conrelid = 'auditoriums'::regclass AND (c.conname = 'chk_auditoriums_status' OR c.conname = 'auditoriums_auditorium_status_check')
                    ) THEN
                        ALTER TABLE auditoriums ADD CONSTRAINT chk_auditoriums_status CHECK (auditorium_status IN ('ACTIVE', 'INACTIVE', 'DELETED'));
                    END IF;

                    -- Sections constraint
                    IF EXISTS (
                        SELECT 1 FROM pg_constraint c
                        WHERE c.conrelid = 'sections'::regclass AND (c.conname = 'chk_sections_status' OR c.conname = 'sections_section_status_check')
                          AND pg_get_constraintdef(c.oid) NOT LIKE '%DELETED%'
                    ) THEN
                        ALTER TABLE sections DROP CONSTRAINT IF EXISTS chk_sections_status;
                        ALTER TABLE sections DROP CONSTRAINT IF EXISTS sections_section_status_check;
                    END IF;
                    IF NOT EXISTS (
                        SELECT 1 FROM pg_constraint c
                        WHERE c.conrelid = 'sections'::regclass AND (c.conname = 'chk_sections_status' OR c.conname = 'sections_section_status_check')
                    ) THEN
                        ALTER TABLE sections ADD CONSTRAINT chk_sections_status CHECK (section_status IN ('ACTIVE', 'INACTIVE', 'DELETED'));
                    END IF;

                    -- Seats constraint
                    IF EXISTS (
                        SELECT 1 FROM pg_constraint c
                        WHERE c.conrelid = 'seats'::regclass AND (c.conname = 'chk_seats_status' OR c.conname = 'seats_seat_status_check')
                          AND pg_get_constraintdef(c.oid) NOT LIKE '%DELETED%'
                    ) THEN
                        ALTER TABLE seats DROP CONSTRAINT IF EXISTS chk_seats_status;
                        ALTER TABLE seats DROP CONSTRAINT IF EXISTS seats_seat_status_check;
                    END IF;
                    IF NOT EXISTS (
                        SELECT 1 FROM pg_constraint c
                        WHERE c.conrelid = 'seats'::regclass AND (c.conname = 'chk_seats_status' OR c.conname = 'seats_seat_status_check')
                    ) THEN
                        ALTER TABLE seats ADD CONSTRAINT chk_seats_status CHECK (seat_status IN ('ACTIVE', 'INACTIVE', 'DELETED'));
                    END IF;
                END $$;
            """);

            // 10. Section Name Normalization Collision Check & Normalization
            try (var rs = stmt.executeQuery("""
                SELECT auditorium_id, UPPER(TRIM(section_name)) AS norm_name, COUNT(*) AS cnt
                FROM sections
                GROUP BY auditorium_id, UPPER(TRIM(section_name))
                HAVING COUNT(*) > 1
            """)) {
                if (rs.next()) {
                    long aid = rs.getLong("auditorium_id");
                    String normName = rs.getString("norm_name");
                    long cnt = rs.getLong("cnt");
                    throw new IllegalStateException(String.format(
                            "Database migration aborted: detected duplicate section name '%s' (%d occurrences) in auditorium %d upon uppercase normalization",
                            normName, cnt, aid));
                }
            }
            stmt.execute("UPDATE sections SET section_name = UPPER(TRIM(section_name)) WHERE section_name != UPPER(TRIM(section_name))");

            // 11. Add composite unique constraint on sections(section_id, auditorium_id) for composite FK
            stmt.execute("""
                DO $$
                BEGIN
                    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'sections'::regclass AND conname = 'uk_sections_section_auditorium') THEN
                        ALTER TABLE sections ADD CONSTRAINT uk_sections_section_auditorium UNIQUE (section_id, auditorium_id);
                    END IF;
                END $$;
            """);

            // 12. Add auditorium_id column to seats and backfill
            stmt.execute("ALTER TABLE seats ADD COLUMN IF NOT EXISTS auditorium_id BIGINT");
            stmt.execute("""
                UPDATE seats s
                SET auditorium_id = sec.auditorium_id
                FROM sections sec
                WHERE s.section_id = sec.section_id
                  AND s.auditorium_id IS NULL
            """);

            try (var rs = stmt.executeQuery("SELECT COUNT(*) AS cnt FROM seats WHERE auditorium_id IS NULL")) {
                if (rs.next() && rs.getLong("cnt") > 0) {
                    throw new IllegalStateException("Database migration aborted: orphaned seats found with invalid section_id");
                }
            }
            stmt.execute("ALTER TABLE seats ALTER COLUMN auditorium_id SET NOT NULL");

            // 13. Establish foreign keys
            stmt.execute("""
                DO $$
                BEGIN
                    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'seats'::regclass AND conname = 'fk_seats_auditorium') THEN
                        ALTER TABLE seats ADD CONSTRAINT fk_seats_auditorium FOREIGN KEY (auditorium_id) REFERENCES auditoriums(auditorium_id);
                    END IF;
                    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'seats'::regclass AND conname = 'fk_seats_section_auditorium') THEN
                        ALTER TABLE seats ADD CONSTRAINT fk_seats_section_auditorium FOREIGN KEY (section_id, auditorium_id) REFERENCES sections(section_id, auditorium_id);
                    END IF;
                END $$;
            """);

            // 13b. Auto-populate seats.auditorium_id trigger when omitted in raw SQL inserts
            stmt.execute("""
                CREATE OR REPLACE FUNCTION trg_populate_seat_auditorium_id()
                RETURNS TRIGGER AS $$
                BEGIN
                    IF NEW.auditorium_id IS NULL AND NEW.section_id IS NOT NULL THEN
                        SELECT auditorium_id INTO NEW.auditorium_id FROM sections WHERE section_id = NEW.section_id;
                    END IF;
                    RETURN NEW;
                END;
                $$ LANGUAGE plpgsql;

                DROP TRIGGER IF EXISTS trg_seats_auditorium_id ON seats;
                CREATE TRIGGER trg_seats_auditorium_id
                BEFORE INSERT ON seats
                FOR EACH ROW
                EXECUTE FUNCTION trg_populate_seat_auditorium_id();
            """);

            // 14. Collision Check: Auditorium-wide Grid Coordinates (Non-Deleted Seats)
            try (var rs = stmt.executeQuery("""
                SELECT auditorium_id, grid_row, grid_col, COUNT(*) AS cnt
                FROM seats
                WHERE seat_status != 'DELETED'
                GROUP BY auditorium_id, grid_row, grid_col
                HAVING COUNT(*) > 1
            """)) {
                if (rs.next()) {
                    long aid = rs.getLong("auditorium_id");
                    int r = rs.getInt("grid_row");
                    int c = rs.getInt("grid_col");
                    long cnt = rs.getLong("cnt");
                    throw new IllegalStateException(String.format(
                            "Database migration aborted: detected duplicate grid coordinates (row %d, col %d, %d occurrences) for non-deleted seats in auditorium %d",
                            r, c, cnt, aid));
                }
            }

            // 15. Collision Check: Section-scoped Physical Row + Position (Non-Deleted Seats, Case-Sensitive Trimmed)
            try (var rs = stmt.executeQuery("""
                SELECT section_id, btrim(row_name) AS norm_row, seat_position, COUNT(*) AS cnt
                FROM seats
                WHERE seat_status != 'DELETED'
                GROUP BY section_id, btrim(row_name), seat_position
                HAVING COUNT(*) > 1
            """)) {
                if (rs.next()) {
                    long sid = rs.getLong("section_id");
                    String row = rs.getString("norm_row");
                    int pos = rs.getInt("seat_position");
                    long cnt = rs.getLong("cnt");
                    throw new IllegalStateException(String.format(
                            "Database migration aborted: detected duplicate physical seat '%s%d' (%d occurrences) for non-deleted seats in section %d when trimming row_name",
                            row, pos, cnt, sid));
                }
            }
            stmt.execute("UPDATE seats SET row_name = btrim(row_name) WHERE row_name != btrim(row_name)");

            // 16. Drop legacy table-level unique constraints safely
            stmt.execute("ALTER TABLE seats DROP CONSTRAINT IF EXISTS uk_seats_section_grid");
            stmt.execute("DROP INDEX IF EXISTS uk_seats_section_grid");
            stmt.execute("ALTER TABLE seats DROP CONSTRAINT IF EXISTS uk_seats_section_row_position");
            stmt.execute("DROP INDEX IF EXISTS uk_seats_section_row_position");

            // 17. Create partial unique indexes allowing DELETED coordinate and label reuse
            stmt.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS uk_seats_auditorium_grid
                ON seats (auditorium_id, grid_row, grid_col)
                WHERE seat_status != 'DELETED'
            """);

            stmt.execute("""
                DO $$
                BEGIN
                    IF EXISTS (
                        SELECT 1 FROM pg_indexes
                        WHERE tablename = 'seats'
                          AND indexname = 'uk_seats_section_row_position'
                          AND indexdef NOT LIKE '%btrim%'
                    ) THEN
                        DROP INDEX IF EXISTS uk_seats_section_row_position;
                    END IF;
                END $$;

                CREATE UNIQUE INDEX IF NOT EXISTS uk_seats_section_row_position
                ON seats (section_id, btrim(row_name), seat_position)
                WHERE seat_status != 'DELETED'
            """);

            log.info("Pre-JPA database migration for theatre hierarchy completed successfully.");
        } catch (IllegalStateException ex) {
            log.error("Fatal: Pre-JPA database migration aborted: {}", ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.error("Fatal: Pre-JPA database migration failed: {}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to execute Pre-JPA database migration for theatre hierarchy", ex);
        }
    }
}
