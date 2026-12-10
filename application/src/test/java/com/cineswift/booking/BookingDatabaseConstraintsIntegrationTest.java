package com.cineswift.booking;

import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.common.util.DatabaseConstraintUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class BookingDatabaseConstraintsIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;
    private final java.util.List<Long> createdShowIds = new java.util.ArrayList<>();

    @org.junit.jupiter.api.BeforeEach
    void initRegistry() {
        registry = registryProvider.getObject();
        createdShowIds.clear();
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        if (registry != null) {
            for (Long showId : createdShowIds) {
                registry.registerBookings(jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, showId));
            }
            registry.cleanUp();
        }
        createdShowIds.clear();
    }

    @Test
    @DisplayName("Catalog: seats table has composite unique constraint uk_seats_id_section")
    void testSeatsCompositeUniqueConstraintVerifiedInCatalog() {
        String query = """
                SELECT c.conname,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = c.conrelid AND attnum = ANY(c.conkey)
                           ORDER BY array_position(c.conkey, attnum)
                       ), ',') AS local_columns
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                WHERE t.relname = 'seats' AND c.conname = 'uk_seats_id_section' AND c.contype = 'u'
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(query);
        assertThat(rows).isNotEmpty();
        assertThat(rows.getFirst().get("local_columns")).isEqualTo("seat_id,section_id");
    }

    @Test
    @DisplayName("Catalog: show_section_prices constraints verified in PostgreSQL catalog")
    void testShowSectionPricesConstraintsVerifiedInCatalog() {
        String query = """
                SELECT c.conname, c.contype::text as contype, ft.relname AS foreign_table,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = c.conrelid AND attnum = ANY(c.conkey)
                           ORDER BY array_position(c.conkey, attnum)
                       ), ',') AS local_columns
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                LEFT JOIN pg_class ft ON c.confrelid = ft.oid
                WHERE t.relname = 'show_section_prices'
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(query);
        Map<String, Map<String, Object>> byName = rows.stream()
                .collect(java.util.stream.Collectors.toMap(r -> (String) r.get("conname"), r -> r));

        assertThat(byName).containsKey("uk_show_section_prices_show_section");
        assertThat(byName.get("uk_show_section_prices_show_section").get("local_columns")).isEqualTo("show_id,section_id");

        assertThat(byName).containsKey("fk_ssp_show");
        assertThat(byName.get("fk_ssp_show").get("foreign_table")).isEqualTo("shows");

        assertThat(byName).containsKey("fk_ssp_section");
        assertThat(byName.get("fk_ssp_section").get("foreign_table")).isEqualTo("sections");

        assertThat(byName).containsKey("chk_ssp_price_positive");
    }

    @Test
    @DisplayName("Catalog: bookings constraints verified in PostgreSQL catalog")
    void testBookingsConstraintsVerifiedInCatalog() {
        String query = """
                SELECT c.conname, c.contype::text as contype, ft.relname AS foreign_table,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = c.conrelid AND attnum = ANY(c.conkey)
                           ORDER BY array_position(c.conkey, attnum)
                       ), ',') AS local_columns
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                LEFT JOIN pg_class ft ON c.confrelid = ft.oid
                WHERE t.relname = 'bookings'
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(query);
        Map<String, Map<String, Object>> byName = rows.stream()
                .collect(java.util.stream.Collectors.toMap(r -> (String) r.get("conname"), r -> r));

        assertThat(byName).containsKey("uk_bookings_reference");
        assertThat(byName).containsKey("uk_bookings_hold_id");
        assertThat(byName).containsKey("uk_bookings_id_show");
        assertThat(byName.get("uk_bookings_id_show").get("local_columns")).isEqualTo("booking_id,show_id");

        assertThat(byName).containsKey("fk_bookings_user");
        assertThat(byName.get("fk_bookings_user").get("foreign_table")).isEqualTo("users");

        assertThat(byName).containsKey("fk_bookings_show");
        assertThat(byName.get("fk_bookings_show").get("foreign_table")).isEqualTo("shows");

        assertThat(byName).containsKey("chk_bookings_status");
        assertThat(byName).containsKey("chk_bookings_amount_positive");
    }

    @Test
    @DisplayName("Catalog: booking_seats constraints and partial unique index verified in PostgreSQL catalog")
    void testBookingSeatsConstraintsAndPartialUniqueIndexVerifiedInCatalog() {
        String queryConstraints = """
                SELECT c.conname, ft.relname AS foreign_table,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = c.conrelid AND attnum = ANY(c.conkey)
                           ORDER BY array_position(c.conkey, attnum)
                       ), ',') AS local_columns
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                LEFT JOIN pg_class ft ON c.confrelid = ft.oid
                WHERE t.relname = 'booking_seats'
                """;
        List<Map<String, Object>> constraintRows = jdbcTemplate.queryForList(queryConstraints);
        Map<String, Map<String, Object>> byName = constraintRows.stream()
                .collect(java.util.stream.Collectors.toMap(r -> (String) r.get("conname"), r -> r));

        assertThat(byName).containsKey("fk_booking_seats_booking_show");
        assertThat(byName.get("fk_booking_seats_booking_show").get("foreign_table")).isEqualTo("bookings");
        assertThat(byName.get("fk_booking_seats_booking_show").get("local_columns")).isEqualTo("booking_id,show_id");

        assertThat(byName).containsKey("fk_booking_seats_seat_section");
        assertThat(byName.get("fk_booking_seats_seat_section").get("foreign_table")).isEqualTo("seats");
        assertThat(byName.get("fk_booking_seats_seat_section").get("local_columns")).isEqualTo("seat_id,section_id");

        assertThat(byName).containsKey("fk_booking_seats_show");
        assertThat(byName.get("fk_booking_seats_show").get("foreign_table")).isEqualTo("shows");

        assertThat(byName).containsKey("fk_booking_seats_inventory_composite");
        assertThat(byName.get("fk_booking_seats_inventory_composite").get("foreign_table")).isEqualTo("show_inventory");
        assertThat(byName.get("fk_booking_seats_inventory_composite").get("local_columns")).isEqualTo("show_inventory_id,show_id,seat_id");

        assertThat(byName).containsKey("chk_booking_seats_status");
        assertThat(byName).containsKey("chk_booking_seats_price_positive");

        // Partial unique index verification
        String queryIndex = """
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
                WHERE c.relname = 'uk_booking_seats_active' AND t.relname = 'booking_seats'
                """;
        List<Map<String, Object>> indexRows = jdbcTemplate.queryForList(queryIndex);
        assertThat(indexRows).isNotEmpty();
        Map<String, Object> indexMeta = indexRows.getFirst();

        assertThat(indexMeta.get("indisunique")).isEqualTo(true);
        assertThat(indexMeta.get("indisvalid")).isEqualTo(true);
        assertThat(indexMeta.get("indisready")).isEqualTo(true);
        assertThat(indexMeta.get("indexed_columns")).isEqualTo("show_id,seat_id");
        assertThat((String) indexMeta.get("predicate")).contains("seat_status").contains("BOOKED");
    }

    @Test
    @DisplayName("Catalog: show_inventory constraints and unique indexes verified in PostgreSQL catalog")
    void testShowInventoryConstraintsVerifiedInCatalog() {
        String queryConstraints = """
                SELECT c.conname, ft.relname AS foreign_table,
                       array_to_string(ARRAY(
                           SELECT attname FROM pg_attribute
                           WHERE attrelid = c.conrelid AND attnum = ANY(c.conkey)
                           ORDER BY array_position(c.conkey, attnum)
                       ), ',') AS local_columns
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                LEFT JOIN pg_class ft ON c.confrelid = ft.oid
                WHERE t.relname = 'show_inventory'
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(queryConstraints);
        Map<String, Map<String, Object>> byName = rows.stream()
                .collect(java.util.stream.Collectors.toMap(r -> (String) r.get("conname"), r -> r));

        assertThat(byName).containsKey("uk_show_inventory_show_seat");
        assertThat(byName.get("uk_show_inventory_show_seat").get("local_columns")).isEqualTo("show_id,seat_id");

        assertThat(byName).containsKey("uk_show_inventory_id_show_seat");
        assertThat(byName.get("uk_show_inventory_id_show_seat").get("local_columns")).isEqualTo("show_inventory_id,show_id,seat_id");

        assertThat(byName).containsKey("fk_show_inventory_show");
        assertThat(byName.get("fk_show_inventory_show").get("foreign_table")).isEqualTo("shows");

        assertThat(byName).containsKey("fk_show_inventory_seat");
        assertThat(byName.get("fk_show_inventory_seat").get("foreign_table")).isEqualTo("seats");

        assertThat(byName).containsKey("chk_show_inventory_status");
    }

    @Test
    @DisplayName("Partial unique index: duplicate active booking for same (show_id, seat_id) is rejected")
    void testPartialUniqueIndex_duplicateActiveBookingRejected() {
        TestFixture fixture = createTestFixture();

        // 1. Create first active booking
        transactionTemplate.executeWithoutResult(status -> {
            Booking b1 = Booking.builder()
                    .bookingReference("BKG-" + UUID.randomUUID().toString().substring(0, 8))
                    .holdId(UUID.randomUUID().toString())
                    .userId(fixture.userId)
                    .showId(fixture.showId)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .totalAmount(new BigDecimal("250.00"))
                    .build();
            b1 = bookingRepository.save(b1);

            BookingSeat bs1 = BookingSeat.builder()
                    .bookingId(b1.getBookingId())
                    .showId(fixture.showId)
                    .seatId(fixture.seatId)
                    .sectionId(fixture.sectionId)
                    .showInventoryId(fixture.showInventoryId)
                    .price(new BigDecimal("250.00"))
                    .seatStatus(BookingSeatStatus.BOOKED)
                    .build();
            bookingSeatRepository.save(bs1);
        });

        // 2. Second booking attempting to book the same seat for same show must fail on partial index
        assertThatThrownBy(() -> {
            transactionTemplate.executeWithoutResult(status -> {
                Booking b2 = Booking.builder()
                        .bookingReference("BKG-" + UUID.randomUUID().toString().substring(0, 8))
                        .holdId(UUID.randomUUID().toString())
                        .userId(fixture.userId)
                        .showId(fixture.showId)
                        .bookingStatus(BookingStatus.CONFIRMED)
                        .totalAmount(new BigDecimal("250.00"))
                        .build();
                b2 = bookingRepository.save(b2);

                BookingSeat bs2 = BookingSeat.builder()
                        .bookingId(b2.getBookingId())
                        .showId(fixture.showId)
                        .seatId(fixture.seatId)
                        .sectionId(fixture.sectionId)
                        .showInventoryId(fixture.showInventoryId)
                        .price(new BigDecimal("250.00"))
                        .seatStatus(BookingSeatStatus.BOOKED)
                        .build();
                bookingSeatRepository.save(bs2);
            });
        }).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(ex, "uk_booking_seats_active")).isTrue());
    }

    @Test
    @DisplayName("Partial unique index: cancelled booking allows subsequent active booking for same seat")
    void testPartialUniqueIndex_cancelledBookingAllowsSubsequentActiveBooking() {
        TestFixture fixture = createTestFixture();

        // 1. First booking with CANCELLED seat status
        transactionTemplate.executeWithoutResult(status -> {
            Booking b1 = Booking.builder()
                    .bookingReference("BKG-" + UUID.randomUUID().toString().substring(0, 8))
                    .holdId(UUID.randomUUID().toString())
                    .userId(fixture.userId)
                    .showId(fixture.showId)
                    .bookingStatus(BookingStatus.CANCELLED)
                    .totalAmount(new BigDecimal("250.00"))
                    .build();
            b1 = bookingRepository.save(b1);

            BookingSeat bs1 = BookingSeat.builder()
                    .bookingId(b1.getBookingId())
                    .showId(fixture.showId)
                    .seatId(fixture.seatId)
                    .sectionId(fixture.sectionId)
                    .showInventoryId(fixture.showInventoryId)
                    .price(new BigDecimal("250.00"))
                    .seatStatus(BookingSeatStatus.CANCELLED)
                    .build();
            bookingSeatRepository.save(bs1);
        });

        // 2. Subsequent booking with BOOKED status succeeds!
        transactionTemplate.executeWithoutResult(status -> {
            Booking b2 = Booking.builder()
                    .bookingReference("BKG-" + UUID.randomUUID().toString().substring(0, 8))
                    .holdId(UUID.randomUUID().toString())
                    .userId(fixture.userId)
                    .showId(fixture.showId)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .totalAmount(new BigDecimal("250.00"))
                    .build();
            b2 = bookingRepository.save(b2);

            BookingSeat bs2 = BookingSeat.builder()
                    .bookingId(b2.getBookingId())
                    .showId(fixture.showId)
                    .seatId(fixture.seatId)
                    .sectionId(fixture.sectionId)
                    .showInventoryId(fixture.showInventoryId)
                    .price(new BigDecimal("250.00"))
                    .seatStatus(BookingSeatStatus.BOOKED)
                    .build();
            BookingSeat saved = bookingSeatRepository.save(bs2);
            assertThat(saved.getBookingSeatId()).isNotNull();
        });
    }

    @Test
    @DisplayName("Referential integrity: ON DELETE RESTRICT on fk_bookings_show prevents deleting show with bookings")
    void testBookingsRestrictDeleteOnShow() {
        TestFixture fixture = createTestFixture();

        transactionTemplate.executeWithoutResult(status -> {
            Booking b = Booking.builder()
                    .bookingReference("BKG-" + UUID.randomUUID().toString().substring(0, 8))
                    .holdId(UUID.randomUUID().toString())
                    .userId(fixture.userId)
                    .showId(fixture.showId)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .totalAmount(new BigDecimal("250.00"))
                    .build();
            bookingRepository.save(b);
        });

        assertThatThrownBy(() -> {
            transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.update("DELETE FROM shows WHERE show_id = ?", fixture.showId);
            });
        }).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(ex, "fk_bookings_show")).isTrue());
    }

    @Test
    @DisplayName("Composite Foreign Key: fk_booking_seats_booking_show rejects mismatched show_id")
    void testCompositeForeignKey_mismatchedBookingShowRejected() {
        TestFixture fixture = createTestFixture();

        transactionTemplate.executeWithoutResult(status -> {
            Booking b = Booking.builder()
                    .bookingReference("BKG-" + UUID.randomUUID().toString().substring(0, 8))
                    .holdId(UUID.randomUUID().toString())
                    .userId(fixture.userId)
                    .showId(fixture.showId)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .totalAmount(new BigDecimal("250.00"))
                    .build();
            b = bookingRepository.save(b);

            final Long bookingId = b.getBookingId();

            // Attempting to insert a booking_seat with show_id = 999999 (mismatched vs booking.show_id)
            assertThatThrownBy(() -> {
                jdbcTemplate.update("""
                        INSERT INTO booking_seats (booking_id, show_id, seat_id, section_id, show_inventory_id, price, seat_status, created_at)
                        VALUES (?, ?, ?, ?, ?, 250.00, 'BOOKED', NOW())
                        """, bookingId, 999999L, fixture.seatId, fixture.sectionId, fixture.showInventoryId);
            }).isInstanceOf(DataIntegrityViolationException.class)
                    .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(ex, "fk_booking_seats_booking_show", "fk_booking_seats_show", "fk_booking_seats_inventory_composite")).isTrue());
        });
    }

    @Test
    @DisplayName("Composite Foreign Key: fk_booking_seats_inventory_composite rejects mismatched show_inventory_id")
    void testCompositeForeignKey_mismatchedShowInventoryCompositeRejected() {
        TestFixture fixture = createTestFixture();

        transactionTemplate.executeWithoutResult(status -> {
            Booking b = Booking.builder()
                    .bookingReference("BKG-" + UUID.randomUUID().toString().substring(0, 8))
                    .holdId(UUID.randomUUID().toString())
                    .userId(fixture.userId)
                    .showId(fixture.showId)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .totalAmount(new BigDecimal("250.00"))
                    .build();
            b = bookingRepository.save(b);

            final Long bookingId = b.getBookingId();

            // Attempting to insert a booking_seat with an invalid show_inventory_id (999999L)
            assertThatThrownBy(() -> {
                jdbcTemplate.update("""
                        INSERT INTO booking_seats (booking_id, show_id, seat_id, section_id, show_inventory_id, price, seat_status, created_at)
                        VALUES (?, ?, ?, ?, ?, 250.00, 'BOOKED', NOW())
                        """, bookingId, fixture.showId, fixture.seatId, fixture.sectionId, 999999L);
            }).isInstanceOf(DataIntegrityViolationException.class)
                    .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(ex, "fk_booking_seats_inventory_composite")).isTrue());
        });
    }

    private record TestFixture(Long userId, Long theatreId, Long auditoriumId, Long sectionId, Long seatId, Long showId, Long showInventoryId) {}

    private TestFixture createTestFixture() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. Insert user
        Long userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Test User', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "user_" + suffix + "@test.com");


        // 2. Insert theatre
        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, userId);

        // 3. Insert auditorium
        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, rows, columns, created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        // 4. Insert section
        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Standard', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        // 5. Insert seat
        Long seatId = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        // 6. Ensure movie, certificate, language, projection, schedule exist
        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) " +
                        "VALUES (?, 'Universal') RETURNING certificate_id",
                Long.class, "U " + suffix);

        Long langId = jdbcTemplate.queryForObject(
                "INSERT INTO languages (language_name) " +
                        "VALUES (?) RETURNING language_id",
                Long.class, "Lang " + suffix);

        Long projId = jdbcTemplate.queryForObject(
                "INSERT INTO projections (projection_name, created_at, updated_at) " +
                        "VALUES (?, NOW(), NOW()) RETURNING projection_id",
                Long.class, "Proj " + suffix);

        Long movieId = jdbcTemplate.queryForObject(
                "INSERT INTO movies (movie_title, movie_description, created_at, updated_at) " +
                        "VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + suffix);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);

        Long releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 120, '2026-10-01', NOW(), NOW())",
                movieId, releaseId, langId, certId);

        Long scheduleId = jdbcTemplate.queryForObject(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (?, '2026-10-01', '2026-10-31', '2026-09-25', 'ACTIVE', NOW(), NOW()) RETURNING schedule_id",
                Long.class, theatreId);

        jdbcTemplate.update(
                "INSERT INTO schedule_movie_release (schedule_id, movie_id, movie_release_id, created_at) VALUES (?, ?, ?, NOW())",
                scheduleId, movieId, releaseId);

        Long showId = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        Long showInventoryId = jdbcTemplate.queryForObject(
                "INSERT INTO show_inventory (show_id, seat_id, status, version, created_at, updated_at) " +
                        "VALUES (?, ?, 'AVAILABLE', 0, NOW(), NOW()) RETURNING show_inventory_id",
                Long.class, showId, seatId);

        createdShowIds.add(showId);
        registry.registerUser(userId);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(auditoriumId);
        registry.registerSection(sectionId);
        registry.registerSeat(seatId);
        registry.registerCertificate(certId);
        registry.registerLanguage(langId);
        registry.registerProjection(projId);
        registry.registerMovie(movieId);
        registry.registerMovieProjection(movieId, projId);
        registry.registerMovieRelease(movieId, releaseId);
        registry.registerSchedule(scheduleId);
        registry.registerScheduleMovieRelease(scheduleId, movieId, releaseId);
        registry.registerShow(showId);
        registry.registerShowInventoryCache(showId);

        return new TestFixture(userId, theatreId, auditoriumId, sectionId, seatId, showId, showInventoryId);
    }
}


