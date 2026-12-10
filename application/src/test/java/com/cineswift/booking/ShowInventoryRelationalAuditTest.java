package com.cineswift.booking;

import com.cineswift.booking.internal.schema.BookingDatabaseInitializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ShowInventoryRelationalAuditTest {

    @Autowired
    private BookingDatabaseInitializer bookingDatabaseInitializer;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    @Test
    @DisplayName("Relational Audit: Clean database passes startup audit without exceptions")
    void testAuditRelationalConsistency_cleanDatabasePasses() {
        // Must succeed without throwing
        bookingDatabaseInitializer.run(new DefaultApplicationArguments());
    }

    @Test
    @DisplayName("Relational Audit: Inconsistent cross-auditorium show_inventory record causes startup failure")
    void testAuditRelationalConsistency_crossAuditoriumRecordFails() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. Create a user
        Long userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Audit User', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "audit_" + suffix + "@test.com");

        // 2. Create theatre with TWO auditoriums
        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, 'Audit St', 'BLR', 'KA', 'Area', '560001', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, userId);

        Long aud1 = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, 'Aud 1', 5, 5, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId);

        Long aud2 = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, 'Aud 2', 5, 5, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId);

        // Section & Seat in Aud 2
        Long secAud2 = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Sec 2', NOW(), NOW()) RETURNING section_id",
                Long.class, aud2);

        Long seatInAud2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, secAud2);

        // Show configured for Aud 1
        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) VALUES (?, 'U') RETURNING certificate_id",
                Long.class, "Cert " + suffix);
        Long langId = jdbcTemplate.queryForObject(
                "INSERT INTO languages (language_name) VALUES (?) RETURNING language_id",
                Long.class, "Lang " + suffix);
        Long projId = jdbcTemplate.queryForObject(
                "INSERT INTO projections (projection_name, created_at, updated_at) VALUES (?, NOW(), NOW()) RETURNING projection_id",
                Long.class, "Proj " + suffix);
        Long movieId = jdbcTemplate.queryForObject(
                "INSERT INTO movies (movie_title, movie_description, created_at, updated_at) VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + suffix);
        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);
        jdbcTemplate.update("INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) VALUES (?, 1, ?, ?, 100, '2026-10-01', NOW(), NOW())",
                movieId, langId, certId);
        Long schedId = jdbcTemplate.queryForObject(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) VALUES (?, '2026-10-01', '2026-10-31', '2026-09-25', 'ACTIVE', NOW(), NOW()) RETURNING schedule_id",
                Long.class, theatreId);
        jdbcTemplate.update("INSERT INTO schedule_movie_release (schedule_id, movie_id, movie_release_id, created_at) VALUES (?, ?, 1, NOW())", schedId, movieId);

        Long showInAud1 = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, 1, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, schedId, movieId, aud1, projId);

        com.cineswift.test.util.TestFixtureRegistry registry = registryProvider.getObject();
        registry.registerUser(userId);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(aud1);
        registry.registerAuditorium(aud2);
        registry.registerSection(secAud2);
        registry.registerSeat(seatInAud2);
        registry.registerCertificate(certId);
        registry.registerLanguage(langId);
        registry.registerProjection(projId);
        registry.registerMovie(movieId);
        registry.registerMovieProjection(movieId, projId);
        registry.registerMovieRelease(movieId, 1L);
        registry.registerSchedule(schedId);
        registry.registerScheduleMovieRelease(schedId, movieId, 1L);
        registry.registerShow(showInAud1);
        registry.registerShowInventoryCache(showInAud1);

        // Corrupt inventory: insert seat from Aud 2 into show for Aud 1
        Long invalidInvId = jdbcTemplate.queryForObject(
                "INSERT INTO show_inventory (show_id, seat_id, status, version, created_at, updated_at) " +
                        "VALUES (?, ?, 'AVAILABLE', 0, NOW(), NOW()) RETURNING show_inventory_id",
                Long.class, showInAud1, seatInAud2);

        try {
            assertThatThrownBy(() -> bookingDatabaseInitializer.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Database integrity failure: detected show_inventory records with seats not belonging to show's auditorium");
        } finally {
            // Clean up corrupt row and test hierarchy to avoid polluting subsequent tests
            try {
                jdbcTemplate.update("DELETE FROM show_inventory WHERE show_inventory_id = ?", invalidInvId);
            } finally {
                registry.cleanUp();
            }
        }
    }
}

