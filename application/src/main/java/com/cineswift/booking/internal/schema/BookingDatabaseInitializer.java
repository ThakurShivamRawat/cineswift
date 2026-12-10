package com.cineswift.booking.internal.schema;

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

/**
 * Idempotently creates and strictly verifies database constraints and the partial unique index
 * for the booking module against PostgreSQL system catalogs (pg_constraint, pg_class, pg_attribute, pg_index).
 *
 * <p>Fails fast on application startup with {@link IllegalStateException} if any constraint
 * cannot be verified or does not match specification.</p>
 */
@Component
@Order(3)
@RequiredArgsConstructor
@Slf4j
public class BookingDatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("Verifying and initializing database constraints and partial indexes for booking module...");

        // Step 1: Ensure composite unique constraint on seats(seat_id, section_id)
        ensureUniqueConstraint(
                "seats",
                "uk_seats_id_section",
                "seat_id,section_id",
                "ALTER TABLE seats ADD CONSTRAINT uk_seats_id_section UNIQUE (seat_id, section_id)"
        );

        // Step 2: Show Section Prices constraints
        ensureUniqueConstraint(
                "show_section_prices",
                "uk_show_section_prices_show_section",
                "show_id,section_id",
                "ALTER TABLE show_section_prices ADD CONSTRAINT uk_show_section_prices_show_section UNIQUE (show_id, section_id)"
        );

        ensureForeignKey(
                "show_section_prices",
                "fk_ssp_show",
                "shows",
                "show_id",
                "show_id",
                "ALTER TABLE show_section_prices ADD CONSTRAINT fk_ssp_show FOREIGN KEY (show_id) REFERENCES shows(show_id) ON DELETE RESTRICT"
        );

        ensureForeignKey(
                "show_section_prices",
                "fk_ssp_section",
                "sections",
                "section_id",
                "section_id",
                "ALTER TABLE show_section_prices ADD CONSTRAINT fk_ssp_section FOREIGN KEY (section_id) REFERENCES sections(section_id) ON DELETE RESTRICT"
        );

        ensureCheckConstraint(
                "show_section_prices",
                "chk_ssp_price_positive",
                List.of("price", ">", "0"),
                "ALTER TABLE show_section_prices ADD CONSTRAINT chk_ssp_price_positive CHECK (price > 0)"
        );

        // Step 3: Bookings table constraints
        ensureUniqueConstraint(
                "bookings",
                "uk_bookings_reference",
                "booking_reference",
                "ALTER TABLE bookings ADD CONSTRAINT uk_bookings_reference UNIQUE (booking_reference)"
        );

        ensureUniqueConstraint(
                "bookings",
                "uk_bookings_hold_id",
                "hold_id",
                "ALTER TABLE bookings ADD CONSTRAINT uk_bookings_hold_id UNIQUE (hold_id)"
        );

        ensureUniqueConstraint(
                "bookings",
                "uk_bookings_id_show",
                "booking_id,show_id",
                "ALTER TABLE bookings ADD CONSTRAINT uk_bookings_id_show UNIQUE (booking_id, show_id)"
        );

        ensureForeignKey(
                "bookings",
                "fk_bookings_user",
                "users",
                "user_id",
                "user_id",
                "ALTER TABLE bookings ADD CONSTRAINT fk_bookings_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE RESTRICT"
        );

        ensureForeignKey(
                "bookings",
                "fk_bookings_show",
                "shows",
                "show_id",
                "show_id",
                "ALTER TABLE bookings ADD CONSTRAINT fk_bookings_show FOREIGN KEY (show_id) REFERENCES shows(show_id) ON DELETE RESTRICT"
        );

        // Ensure payment_deadline column exists
        jdbcTemplate.execute("ALTER TABLE bookings ADD COLUMN IF NOT EXISTS payment_deadline TIMESTAMPTZ");

        // Drop any Hibernate auto-generated legacy check constraint on booking_status
        jdbcTemplate.execute("ALTER TABLE bookings DROP CONSTRAINT IF EXISTS bookings_booking_status_check");

        // Sanitize legacy EXPIRED rows if any exist in the database
        jdbcTemplate.execute("UPDATE bookings SET booking_status = 'CANCELLED' WHERE booking_status = 'EXPIRED'");

        // Idempotently migrate chk_bookings_status to exact set (PENDING_PAYMENT, CONFIRMED, CANCELLED)
        Map<String, Object> currentStatusChk = queryCheckMetadata("bookings", "chk_bookings_status");
        if (currentStatusChk != null) {
            String def = (String) currentStatusChk.get("def");
            boolean hasPending = def != null && def.contains("PENDING_PAYMENT");
            boolean hasConfirmed = def != null && def.contains("CONFIRMED");
            boolean hasCancelled = def != null && def.contains("CANCELLED");
            boolean hasExpired = def != null && def.contains("EXPIRED");
            if (!hasPending || !hasConfirmed || !hasCancelled || hasExpired) {
                log.info("Migrating chk_bookings_status to exact allowed set (PENDING_PAYMENT, CONFIRMED, CANCELLED)...");
                jdbcTemplate.execute("ALTER TABLE bookings DROP CONSTRAINT chk_bookings_status");
            }
        }

        ensureCheckConstraint(
                "bookings",
                "chk_bookings_status",
                List.of("booking_status", "PENDING_PAYMENT", "CONFIRMED", "CANCELLED"),
                "ALTER TABLE bookings ADD CONSTRAINT chk_bookings_status CHECK (booking_status IN ('PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED'))"
        );

        ensureCheckConstraint(
                "bookings",
                "chk_bookings_payment_deadline",
                List.of("booking_status", "payment_deadline"),
                "ALTER TABLE bookings ADD CONSTRAINT chk_bookings_payment_deadline CHECK ((booking_status != 'PENDING_PAYMENT') OR (payment_deadline IS NOT NULL))"
        );

        ensureCheckConstraint(
                "bookings",
                "chk_bookings_amount_positive",
                List.of("total_amount", ">", "0"),
                "ALTER TABLE bookings ADD CONSTRAINT chk_bookings_amount_positive CHECK (total_amount > 0)"
        );

        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_bookings_user_id ON bookings(user_id)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_bookings_show_id ON bookings(show_id)");

        // Step 4: Show Inventory table creation, constraints, and indexes
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS show_inventory (
                    show_inventory_id BIGSERIAL PRIMARY KEY,
                    show_id BIGINT NOT NULL,
                    seat_id BIGINT NOT NULL,
                    status VARCHAR(20) NOT NULL,
                    hold_expires_at TIMESTAMPTZ,
                    version BIGINT NOT NULL DEFAULT 0,
                    hold_id VARCHAR(64),
                    held_by_user_id BIGINT,
                    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                )
                """);

        jdbcTemplate.execute("ALTER TABLE booking_seats ADD COLUMN IF NOT EXISTS show_inventory_id BIGINT");

        ensureUniqueConstraint(
                "show_inventory",
                "uk_show_inventory_show_seat",
                "show_id,seat_id",
                "ALTER TABLE show_inventory ADD CONSTRAINT uk_show_inventory_show_seat UNIQUE (show_id, seat_id)"
        );

        ensureUniqueConstraint(
                "show_inventory",
                "uk_show_inventory_id_show_seat",
                "show_inventory_id,show_id,seat_id",
                "ALTER TABLE show_inventory ADD CONSTRAINT uk_show_inventory_id_show_seat UNIQUE (show_inventory_id, show_id, seat_id)"
        );

        ensureForeignKey(
                "show_inventory",
                "fk_show_inventory_show",
                "shows",
                "show_id",
                "show_id",
                "ALTER TABLE show_inventory ADD CONSTRAINT fk_show_inventory_show FOREIGN KEY (show_id) REFERENCES shows(show_id) ON DELETE RESTRICT"
        );

        ensureForeignKey(
                "show_inventory",
                "fk_show_inventory_seat",
                "seats",
                "seat_id",
                "seat_id",
                "ALTER TABLE show_inventory ADD CONSTRAINT fk_show_inventory_seat FOREIGN KEY (seat_id) REFERENCES seats(seat_id) ON DELETE RESTRICT"
        );

        jdbcTemplate.execute("ALTER TABLE show_inventory DROP CONSTRAINT IF EXISTS show_inventory_status_check");

        migrateShowInventoryConstraintIfMissingInactive("chk_show_inventory_status");
        ensureCheckConstraint(
                "show_inventory",
                "chk_show_inventory_status",
                List.of("status", "AVAILABLE", "HELD", "BOOKED", "INACTIVE"),
                "ALTER TABLE show_inventory ADD CONSTRAINT chk_show_inventory_status CHECK (status IN ('AVAILABLE', 'HELD', 'BOOKED', 'INACTIVE'))"
        );

        // Sanitize existing data safely before enabling hold metadata constraint
        jdbcTemplate.execute("""
                UPDATE show_inventory
                SET hold_id = NULL, held_by_user_id = NULL, hold_expires_at = NULL
                WHERE status IN ('AVAILABLE', 'BOOKED', 'INACTIVE') AND (hold_id IS NOT NULL OR held_by_user_id IS NOT NULL OR hold_expires_at IS NOT NULL)
                """);
        jdbcTemplate.execute("""
                UPDATE show_inventory
                SET status = 'AVAILABLE', hold_id = NULL, held_by_user_id = NULL, hold_expires_at = NULL
                WHERE status = 'HELD' AND (hold_id IS NULL OR held_by_user_id IS NULL OR hold_expires_at IS NULL OR hold_expires_at <= NOW())
                """);

        migrateShowInventoryConstraintIfMissingInactive("chk_show_inventory_hold_metadata");
        ensureCheckConstraint(
                "show_inventory",
                "chk_show_inventory_hold_metadata",
                List.of("status", "AVAILABLE", "HELD", "BOOKED", "INACTIVE", "hold_id", "held_by_user_id", "hold_expires_at"),
                """
                ALTER TABLE show_inventory ADD CONSTRAINT chk_show_inventory_hold_metadata CHECK (
                    (status = 'AVAILABLE' AND hold_id IS NULL AND held_by_user_id IS NULL AND hold_expires_at IS NULL) OR
                    (status = 'HELD' AND hold_id IS NOT NULL AND held_by_user_id IS NOT NULL AND hold_expires_at IS NOT NULL) OR
                    (status = 'BOOKED' AND hold_id IS NULL AND held_by_user_id IS NULL AND hold_expires_at IS NULL) OR
                    (status = 'INACTIVE' AND hold_id IS NULL AND held_by_user_id IS NULL AND hold_expires_at IS NULL)
                )
                """
        );

        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_show_inventory_status_expires ON show_inventory(status, hold_expires_at)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_show_inventory_hold_id ON show_inventory(hold_id)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_show_inventory_show_status ON show_inventory(show_id, status)");

        // Step 5: Relational consistency audit before backfill
        auditRelationalConsistency();

        // Idempotent Backfill of show_inventory and existing booking_seats
        backfillShowInventoryAndBookingSeats();

        // Step 6: Booking Seats table constraints
        ensureForeignKey(
                "booking_seats",
                "fk_booking_seats_booking_show",
                "bookings",
                "booking_id,show_id",
                "booking_id,show_id",
                "ALTER TABLE booking_seats ADD CONSTRAINT fk_booking_seats_booking_show FOREIGN KEY (booking_id, show_id) REFERENCES bookings(booking_id, show_id) ON DELETE RESTRICT"
        );

        ensureForeignKey(
                "booking_seats",
                "fk_booking_seats_seat_section",
                "seats",
                "seat_id,section_id",
                "seat_id,section_id",
                "ALTER TABLE booking_seats ADD CONSTRAINT fk_booking_seats_seat_section FOREIGN KEY (seat_id, section_id) REFERENCES seats(seat_id, section_id) ON DELETE RESTRICT"
        );

        ensureForeignKey(
                "booking_seats",
                "fk_booking_seats_show",
                "shows",
                "show_id",
                "show_id",
                "ALTER TABLE booking_seats ADD CONSTRAINT fk_booking_seats_show FOREIGN KEY (show_id) REFERENCES shows(show_id) ON DELETE RESTRICT"
        );

        // Composite foreign key from booking_seats to show_inventory ensuring exact show_id and seat_id identity
        ensureForeignKey(
                "booking_seats",
                "fk_booking_seats_inventory_composite",
                "show_inventory",
                "show_inventory_id,show_id,seat_id",
                "show_inventory_id,show_id,seat_id",
                "ALTER TABLE booking_seats ADD CONSTRAINT fk_booking_seats_inventory_composite FOREIGN KEY (show_inventory_id, show_id, seat_id) REFERENCES show_inventory(show_inventory_id, show_id, seat_id) ON DELETE RESTRICT"
        );

        ensureCheckConstraint(
                "booking_seats",
                "chk_booking_seats_status",
                List.of("seat_status", "BOOKED", "CANCELLED"),
                "ALTER TABLE booking_seats ADD CONSTRAINT chk_booking_seats_status CHECK (seat_status IN ('BOOKED', 'CANCELLED'))"
        );

        ensureCheckConstraint(
                "booking_seats",
                "chk_booking_seats_price_positive",
                List.of("price", ">", "0"),
                "ALTER TABLE booking_seats ADD CONSTRAINT chk_booking_seats_price_positive CHECK (price > 0)"
        );

        // Step 7: Partial Unique Index uk_booking_seats_active (seat_status = 'BOOKED')
        ensurePartialUniqueIndex(
                "booking_seats",
                "uk_booking_seats_active",
                "show_id,seat_id",
                "CREATE UNIQUE INDEX uk_booking_seats_active ON booking_seats (show_id, seat_id) WHERE (seat_status = 'BOOKED')"
        );

        // Step 8: Relational consistency audit after backfill
        auditRelationalConsistency();

        // Step 9: Initialize and verify singleton reservation_settings
        ensureReservationSettingsInitialized();

        log.info("Booking module database constraints, inventory table, and partial indexes successfully verified in PostgreSQL catalog.");
    }

    private void ensureReservationSettingsInitialized() {
        log.info("Ensuring reservation_settings table and singleton record are initialized...");
        String createTableSql = """
                CREATE TABLE IF NOT EXISTS reservation_settings (
                    id BIGINT PRIMARY KEY,
                    hold_duration_seconds INT NOT NULL,
                    payment_deadline_seconds INT NOT NULL,
                    updated_at TIMESTAMPTZ,
                    updated_by_user_id BIGINT
                )
                """;
        jdbcTemplate.execute(createTableSql);

        String seedSql = """
                INSERT INTO reservation_settings (id, hold_duration_seconds, payment_deadline_seconds, updated_at, updated_by_user_id)
                VALUES (1, 600, 600, NOW(), NULL)
                ON CONFLICT (id) DO NOTHING
                """;
        jdbcTemplate.execute(seedSql);

        ensureCheckConstraint(
                "reservation_settings",
                "chk_reservation_settings_hold_duration_positive",
                List.of("hold_duration_seconds", ">", "0"),
                "ALTER TABLE reservation_settings ADD CONSTRAINT chk_reservation_settings_hold_duration_positive CHECK (hold_duration_seconds > 0)"
        );

        ensureCheckConstraint(
                "reservation_settings",
                "chk_reservation_settings_payment_deadline_positive",
                List.of("payment_deadline_seconds", ">", "0"),
                "ALTER TABLE reservation_settings ADD CONSTRAINT chk_reservation_settings_payment_deadline_positive CHECK (payment_deadline_seconds > 0)"
        );

        ensureCheckConstraint(
                "reservation_settings",
                "chk_reservation_settings_singleton",
                List.of("id", "=", "1"),
                "ALTER TABLE reservation_settings ADD CONSTRAINT chk_reservation_settings_singleton CHECK (id = 1)"
        );

        log.info("Verified and ensured singleton reservation_settings initialized.");
    }

    private void backfillShowInventoryAndBookingSeats() {
        log.info("Checking and executing idempotent show_inventory backfill...");
        // 1. Backfill show_inventory for existing shows using non-deleted physical seats
        String insertInventorySql = """
                INSERT INTO show_inventory (show_id, seat_id, status, version, created_at, updated_at)
                SELECT s.show_id, st.seat_id,
                       CASE WHEN sec.section_status = 'ACTIVE' AND st.seat_status = 'ACTIVE' THEN 'AVAILABLE' ELSE 'INACTIVE' END,
                       0, NOW(), NOW()
                FROM shows s
                JOIN auditoriums a ON s.auditorium_id = a.auditorium_id
                JOIN sections sec ON a.auditorium_id = sec.auditorium_id
                JOIN seats st ON sec.section_id = st.section_id
                WHERE sec.section_status <> 'DELETED'
                  AND st.seat_status <> 'DELETED'
                ON CONFLICT (show_id, seat_id) DO NOTHING
                """;
        int inserted = jdbcTemplate.update(insertInventorySql);
        if (inserted > 0) {
            log.info("Backfilled {} show_inventory records for existing shows.", inserted);
        }

        // 2. Sync confirmed active booking seats to status = 'BOOKED'
        String syncBookedSql = """
                UPDATE show_inventory si
                SET status = 'BOOKED', hold_id = NULL, held_by_user_id = NULL, hold_expires_at = NULL, updated_at = NOW()
                FROM booking_seats bs
                WHERE si.show_id = bs.show_id
                  AND si.seat_id = bs.seat_id
                  AND bs.seat_status = 'BOOKED'
                  AND (si.status != 'BOOKED' OR si.hold_id IS NOT NULL OR si.held_by_user_id IS NOT NULL OR si.hold_expires_at IS NOT NULL)
                """;
        int synced = jdbcTemplate.update(syncBookedSql);
        if (synced > 0) {
            log.info("Synced {} show_inventory records to BOOKED status from active bookings.", synced);
        }

        // 3. Link booking_seats.show_inventory_id
        String linkBookingSeatsSql = """
                UPDATE booking_seats bs
                SET show_inventory_id = si.show_inventory_id
                FROM show_inventory si
                WHERE bs.show_id = si.show_id
                  AND bs.seat_id = si.seat_id
                  AND bs.show_inventory_id IS NULL
                """;
        int linked = jdbcTemplate.update(linkBookingSeatsSql);
        if (linked > 0) {
            log.info("Linked {} booking_seats records to their show_inventory_id.", linked);
        }

        // 4. Verify no unlinked booking_seats remain; if clean, enforce NOT NULL
        Integer unlinked = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking_seats WHERE show_inventory_id IS NULL", Integer.class);
        if (unlinked != null && unlinked == 0) {
            jdbcTemplate.execute("ALTER TABLE booking_seats ALTER COLUMN show_inventory_id SET NOT NULL");
        } else if (unlinked != null && unlinked > 0) {
            throw new IllegalStateException("Database backfill failure: " + unlinked + " booking_seats could not be linked to show_inventory");
        }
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
                    "Database integrity check failed: foreign key '%s' on '%s' could not be verified in PostgreSQL catalog " +
                            "[expected: %s(%s) -> %s(%s), found: %s]",
                    constraintName, tableName, tableName, expectedLocalColumns, expectedForeignTable, expectedForeignColumns, currentFk));
        }

        log.info("Verified foreign key {}: {}({}) -> {}({}) [delete_action={}]",
                constraintName, tableName, expectedLocalColumns, expectedForeignTable, expectedForeignColumns, currentFk.get("confdeltype"));
    }

    private void migrateShowInventoryConstraintIfMissingInactive(String constraintName) {
        Map<String, Object> currentChk = queryCheckMetadata("show_inventory", constraintName);
        if (currentChk != null) {
            String def = (String) currentChk.get("def");
            if (def == null || !def.toUpperCase().contains("INACTIVE")) {
                log.info("Migrating {} on show_inventory to support INACTIVE status...", constraintName);
                jdbcTemplate.execute("ALTER TABLE show_inventory DROP CONSTRAINT " + constraintName);
            }
        }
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

        verifyCheckConstraintSemantics(tableName, constraintName, def);

        log.info("Verified check constraint {}: {}", constraintName, def);
    }


    private void ensurePartialUniqueIndex(String tableName, String indexName, String expectedColumns, String createSql) {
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

        // Normalize predicate by removing PostgreSQL type casts, whitespace, and parens
        String normalized = predicate.replaceAll("::[\\w\\s\\[\\]]+", "")
                .replaceAll("\\s+", "")
                .toLowerCase();
        String stripped = normalized.replace("(", "").replace(")", "");
        if (!stripped.equals("seat_status='booked'")) {
            throw new IllegalStateException(String.format(
                    "Index %s has invalid partial predicate: [raw=%s, normalized=%s]", indexName, predicate, normalized));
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

    private void auditRelationalConsistency() {
        List<Map<String, Object>> inconsistentInventory = jdbcTemplate.queryForList("""
                SELECT si.show_inventory_id, si.show_id, si.seat_id, s.auditorium_id AS show_aud, sec.auditorium_id AS seat_aud
                FROM show_inventory si
                JOIN shows s ON si.show_id = s.show_id
                JOIN seats st ON si.seat_id = st.seat_id
                JOIN sections sec ON st.section_id = sec.section_id
                WHERE s.auditorium_id != sec.auditorium_id
                """);
        if (!inconsistentInventory.isEmpty()) {
            throw new IllegalStateException("Database integrity failure: detected show_inventory records with seats not belonging to show's auditorium: " + inconsistentInventory);
        }
        log.info("Relational consistency audit passed: all show_inventory seats match show auditorium.");
    }

    private void verifyCheckConstraintSemantics(String tableName, String constraintName, String def) {
        String normalized = def.replaceAll("::[\\w\\s\\[\\]]+", "")
                .replaceAll("\\s+", "")
                .toLowerCase();
        String stripped = normalized.replace("(", "").replace(")", "");

        switch (constraintName) {
            case "chk_show_inventory_status" -> {
                if (!stripped.contains("status")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not reference status: " + def);
                }
                Set<String> statuses = extractQuotedTokens(def);
                if (!statuses.equals(Set.of("AVAILABLE", "HELD", "BOOKED", "INACTIVE"))) {
                    throw new IllegalStateException("Constraint " + constraintName + " has mismatched allowed statuses: " + statuses);
                }
            }
            case "chk_booking_seats_status" -> {
                if (!stripped.contains("seat_status")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not reference seat_status: " + def);
                }
                Set<String> statuses = extractQuotedTokens(def);
                if (!statuses.equals(Set.of("BOOKED", "CANCELLED"))) {
                    throw new IllegalStateException("Constraint " + constraintName + " has mismatched allowed statuses: " + statuses);
                }
            }
            case "chk_bookings_status" -> {
                if (!stripped.contains("booking_status")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not reference booking_status: " + def);
                }
                Set<String> statuses = extractQuotedTokens(def);
                if (!statuses.equals(Set.of("PENDING_PAYMENT", "CONFIRMED", "CANCELLED"))) {
                    throw new IllegalStateException("Constraint " + constraintName + " has mismatched allowed statuses: " + statuses);
                }
            }
            case "chk_bookings_payment_deadline" -> {
                if (!stripped.contains("booking_status") || !stripped.contains("payment_deadline")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not reference required columns: " + def);
                }
            }
            case "chk_ssp_price_positive", "chk_booking_seats_price_positive" -> {
                if (!stripped.contains("price>0") || stripped.contains(">=")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not enforce strictly positive price: " + def);
                }
            }
            case "chk_bookings_amount_positive" -> {
                if (!stripped.contains("total_amount>0") || stripped.contains(">=")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not enforce strictly positive total_amount: " + def);
                }
            }
            case "chk_show_inventory_hold_metadata" -> {
                boolean hasAvailableBranch = stripped.contains("status='available'")
                        && stripped.contains("hold_idisnull")
                        && stripped.contains("held_by_user_idisnull")
                        && stripped.contains("hold_expires_atisnull");
                boolean hasHeldBranch = stripped.contains("status='held'")
                        && stripped.contains("hold_idisnotnull")
                        && stripped.contains("held_by_user_idisnotnull")
                        && stripped.contains("hold_expires_atisnotnull");
                boolean hasBookedBranch = stripped.contains("status='booked'")
                        && stripped.contains("hold_idisnull")
                        && stripped.contains("held_by_user_idisnull")
                        && stripped.contains("hold_expires_atisnull");
                boolean hasInactiveBranch = stripped.contains("status='inactive'")
                        && stripped.contains("hold_idisnull")
                        && stripped.contains("held_by_user_idisnull")
                        && stripped.contains("hold_expires_atisnull");
                boolean hasOr = stripped.contains("or");

                if (!hasAvailableBranch || !hasHeldBranch || !hasBookedBranch || !hasInactiveBranch || !hasOr) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not satisfy the hold metadata invariant specification: " + def);
                }
            }
            case "chk_reservation_settings_hold_duration_positive" -> {
                if (!stripped.contains("hold_duration_seconds>0") || stripped.contains(">=")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not enforce strictly positive hold_duration_seconds: " + def);
                }
            }
            case "chk_reservation_settings_payment_deadline_positive" -> {
                if (!stripped.contains("payment_deadline_seconds>0") || stripped.contains(">=")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not enforce strictly positive payment_deadline_seconds: " + def);
                }
            }
            case "chk_reservation_settings_singleton" -> {
                if (!stripped.contains("id=1")) {
                    throw new IllegalStateException("Constraint " + constraintName + " does not enforce singleton id=1: " + def);
                }
            }
            default -> {
            }
        }
    }

    private Set<String> extractQuotedTokens(String def) {
        Set<String> tokens = new java.util.HashSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("'([A-Za-z0-9_]+)'").matcher(def);
        while (m.find()) {
            tokens.add(m.group(1).toUpperCase());
        }
        return tokens;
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

