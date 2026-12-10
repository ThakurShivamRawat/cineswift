package com.cineswift.booking;

import com.cineswift.booking.internal.schema.BookingDatabaseInitializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class DatabaseConstraintSemanticVerificationTest {

    @Autowired
    private BookingDatabaseInitializer bookingDatabaseInitializer;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Catalog Verification: Valid constraints and partial index pass verification")
    void testValidConstraints_passVerification() {
        bookingDatabaseInitializer.run(new DefaultApplicationArguments());
    }

    @Test
    @DisplayName("Catalog Verification: Tampered status check constraint with invalid statuses triggers IllegalStateException")
    void testTamperedStatusCheckConstraint_failsVerification() {
        // Drop and recreate chk_show_inventory_status with invalid status 'INVALID_STATUS' (retaining 'INACTIVE' so migration hook does not auto-heal it)
        jdbcTemplate.execute("ALTER TABLE show_inventory DROP CONSTRAINT chk_show_inventory_status");
        jdbcTemplate.execute("ALTER TABLE show_inventory ADD CONSTRAINT chk_show_inventory_status CHECK (status IN ('AVAILABLE', 'HELD', 'BOOKED', 'INACTIVE', 'INVALID_STATUS'))");

        try {
            assertThatThrownBy(() -> bookingDatabaseInitializer.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("has mismatched allowed statuses");
        } finally {
            // Restore valid constraint
            jdbcTemplate.execute("ALTER TABLE show_inventory DROP CONSTRAINT IF EXISTS chk_show_inventory_status");
            jdbcTemplate.execute("ALTER TABLE show_inventory ADD CONSTRAINT chk_show_inventory_status CHECK (status IN ('AVAILABLE', 'HELD', 'BOOKED', 'INACTIVE'))");
        }
    }

    @Test
    @DisplayName("Catalog Verification: Tampered partial unique index with mismatched predicate triggers IllegalStateException")
    void testTamperedPartialUniqueIndex_failsVerification() {
        // Drop and recreate uk_booking_seats_active with wrong predicate
        jdbcTemplate.execute("DROP INDEX IF EXISTS uk_booking_seats_active");
        jdbcTemplate.execute("CREATE UNIQUE INDEX uk_booking_seats_active ON booking_seats (show_id, seat_id) WHERE (seat_status = 'BOOKED' AND price > 999999)");

        try {
            assertThatThrownBy(() -> bookingDatabaseInitializer.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("has invalid partial predicate");
        } finally {
            // Restore valid index
            jdbcTemplate.execute("DROP INDEX IF EXISTS uk_booking_seats_active");
            jdbcTemplate.execute("CREATE UNIQUE INDEX uk_booking_seats_active ON booking_seats (show_id, seat_id) WHERE (seat_status = 'BOOKED')");
        }
    }

    @Test
    @DisplayName("Catalog Verification: Unvalidated constraint (convalidated = false) triggers IllegalStateException")
    void testUnvalidatedConstraint_failsVerification() {
        // Drop chk_bookings_amount_positive and recreate with NOT VALID
        jdbcTemplate.execute("ALTER TABLE bookings DROP CONSTRAINT chk_bookings_amount_positive");
        jdbcTemplate.execute("ALTER TABLE bookings ADD CONSTRAINT chk_bookings_amount_positive CHECK (total_amount > 0) NOT VALID");

        try {
            assertThatThrownBy(() -> bookingDatabaseInitializer.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("is not validated in PostgreSQL catalog (convalidated=false)");
        } finally {
            // Validate the constraint to restore catalog state
            jdbcTemplate.execute("ALTER TABLE bookings VALIDATE CONSTRAINT chk_bookings_amount_positive");
        }
    }
}

