package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.HoldNotFoundException;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class HoldAtomicExpirationIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId1;
    private Long userId2;
    private Long showId;
    private Long sectionId;
    private Long seatId1;
    private Long seatId2;
    private Long seatId3;

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        if (registry != null) {
            if (showId != null) {
                registry.registerBookings(jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, showId));
            }
            registry.cleanUp();
        }
    }

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        userId1 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'User 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "atomic_u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'User 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "atomic_u2_" + suffix + "@test.com");

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, userId1);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Standard', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId3 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 3, 1, 3, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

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

        showId = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("200.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(userId1);
        registry.registerUser(userId2);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(auditoriumId);
        registry.registerSection(sectionId);
        registry.registerSeat(seatId1);
        registry.registerSeat(seatId2);
        registry.registerSeat(seatId3);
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
    }

    @Test
    @DisplayName("Atomic Expiration: Reclaiming one seat of an expired multi-seat hold releases all seats in that hold")
    void testMultiSeatHoldExpired_reclaimSingleSeatFreesAllSeatsInGroup() {
        // 1. User 1 acquires multi-seat hold on seat 1 and seat 2
        HoldResponse hold1 = holdService.acquireHold(showId, userId1, List.of(seatId1, seatId2));
        assertThat(hold1.getHoldId()).isNotNull();

        List<ShowInventory> rowsBefore = showInventoryRepository.findByHoldId(hold1.getHoldId());
        assertThat(rowsBefore).hasSize(2);
        assertThat(rowsBefore).allMatch(r -> r.getStatus() == ShowInventoryStatus.HELD);

        // 2. Simulate expiration of hold 1 in PostgreSQL
        jdbcTemplate.update(
                "UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(60)),
                hold1.getHoldId());

        // 3. User 2 acquires ONLY seat 1
        HoldResponse hold2 = holdService.acquireHold(showId, userId2, List.of(seatId1));
        assertThat(hold2.getHoldId()).isNotNull();
        assertThat(hold2.getHoldId()).isNotEqualTo(hold1.getHoldId());

        // 4. Verify authoritative database state:
        // Seat 1 is now HELD by user 2 under hold2
        ShowInventory inv1 = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1)).getFirst();
        assertThat(inv1.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(inv1.getHeldByUserId()).isEqualTo(userId2);
        assertThat(inv1.getHoldId()).isEqualTo(hold2.getHoldId());

        // Seat 2 was atomically released as part of the expired group reclamation!
        ShowInventory inv2 = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId2)).getFirst();
        assertThat(inv2.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv2.getHeldByUserId()).isNull();
        assertThat(inv2.getHoldId()).isNull();
        assertThat(inv2.getHoldExpiresAt()).isNull();

        // 5. User 1 or another customer can now immediately acquire Seat 2 without conflict
        HoldResponse hold3 = holdService.acquireHold(showId, userId1, List.of(seatId2));
        assertThat(hold3.getHoldId()).isNotNull();
        assertThat(hold3.getSeatIds()).containsExactly(seatId2);
    }

    @Test
    @DisplayName("Atomic Expiration: Release hold explicitly releases all seats atomically in single transaction")
    void testMultiSeatHold_releaseHoldReleasesAllSeatsAtomically() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1, seatId2, seatId3));
        assertThat(hold.getSeatIds()).hasSize(3);

        holdService.releaseHold(showId, hold.getHoldId(), userId1);

        List<ShowInventory> allSeats = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1, seatId2, seatId3));
        assertThat(allSeats).hasSize(3);
        for (ShowInventory inv : allSeats) {
            assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
            assertThat(inv.getHeldByUserId()).isNull();
            assertThat(inv.getHoldId()).isNull();
            assertThat(inv.getHoldExpiresAt()).isNull();
        }
    }

    @Test
    @DisplayName("Atomic Expiration: Booking creation with expired multi-seat hold fails and reclaims all seats in group")
    void testMultiSeatHold_bookingWithExpiredHoldFailsAndReclaimsSeats() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1, seatId2));

        // Simulate expiration
        jdbcTemplate.update(
                "UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(60)),
                hold.getHoldId());

        CreateBookingRequest req = CreateBookingRequest.builder().holdId(hold.getHoldId()).build();
        assertThatThrownBy(() -> bookingService.createBooking(showId, req, userId1))
                .isInstanceOf(HoldNotFoundException.class);

        // Verify all seats from the expired hold group are reverted to AVAILABLE
        List<ShowInventory> rows = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1, seatId2));
        for (ShowInventory row : rows) {
            assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
            assertThat(row.getHoldId()).isNull();
            assertThat(row.getHeldByUserId()).isNull();
            assertThat(row.getHoldExpiresAt()).isNull();
        }
    }

    @Test
    @DisplayName("Fix 2: releaseHold for expired hold commits cleanup of all rows before throwing HoldNotFoundException")
    void testReleaseExpiredHold_commitsCleanupBeforeThrowingHoldNotFoundException() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1, seatId2));

        // Simulate expiration
        jdbcTemplate.update(
                "UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(60)),
                hold.getHoldId());

        assertThatThrownBy(() -> holdService.releaseHold(showId, hold.getHoldId(), userId1))
                .isInstanceOf(HoldNotFoundException.class);

        // Verify rows are committed as AVAILABLE in PostgreSQL
        List<ShowInventory> rows = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1, seatId2));
        assertThat(rows).hasSize(2);
        for (ShowInventory row : rows) {
            assertThat(row.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
            assertThat(row.getHoldId()).isNull();
            assertThat(row.getHeldByUserId()).isNull();
            assertThat(row.getHoldExpiresAt()).isNull();
        }

        // Another customer can now acquire them
        HoldResponse newHold = holdService.acquireHold(showId, userId2, List.of(seatId1, seatId2));
        assertThat(newHold.getHoldId()).isNotNull();
    }

    @Test
    @DisplayName("Fix 2: releaseHold for nonexistent hold throws HoldNotFoundException without side effects")
    void testReleaseNonExistentHold_throwsHoldNotFoundException() {
        assertThatThrownBy(() -> holdService.releaseHold(showId, "non-existent-hold-uuid", userId1))
                .isInstanceOf(HoldNotFoundException.class);
    }

    @Test
    @DisplayName("Fix 1/3: Concurrent hold acquisitions overlapping expired multi-seat hold are deadlock-free")
    void testConcurrentHoldAcquisition_deadlockFreeOverlappingExpiredHolds() throws Exception {
        // User 1 holds seat 1 and seat 2
        HoldResponse initialHold = holdService.acquireHold(showId, userId1, List.of(seatId1, seatId2));
        assertThat(initialHold.getHoldId()).isNotNull();

        // Expire the hold in PostgreSQL
        jdbcTemplate.update(
                "UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(10)),
                initialHold.getHoldId());

        // Concurrent acquisition:
        // Thread 1 acquires seat 1
        // Thread 2 acquires seat 2
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);

        java.util.concurrent.Future<HoldResponse> future1 = executor.submit(() -> {
            startLatch.await();
            return holdService.acquireHold(showId, userId1, List.of(seatId1));
        });

        java.util.concurrent.Future<HoldResponse> future2 = executor.submit(() -> {
            startLatch.await();
            return holdService.acquireHold(showId, userId2, List.of(seatId2));
        });

        startLatch.countDown();

        HoldResponse r1 = future1.get(10, java.util.concurrent.TimeUnit.SECONDS);
        HoldResponse r2 = future2.get(10, java.util.concurrent.TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(r1).isNotNull();
        assertThat(r2).isNotNull();
        assertThat(r1.getHoldId()).isNotEqualTo(initialHold.getHoldId());
        assertThat(r2.getHoldId()).isNotEqualTo(initialHold.getHoldId());
        assertThat(r1.getHoldId()).isNotEqualTo(r2.getHoldId());

        ShowInventory row1 = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1)).getFirst();
        ShowInventory row2 = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId2)).getFirst();
        assertThat(row1.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(row1.getHoldId()).isEqualTo(r1.getHoldId());
        assertThat(row2.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(row2.getHoldId()).isEqualTo(r2.getHoldId());
    }
}

