package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.SeatUnavailableException;
import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class BookingConcurrencyIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private com.cineswift.show.api.spi.ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long showId;
    private Long sectionId;
    private Long seatId1;
    private Long seatId2;
    private Long seatId3;
    private Long seatId4;
    private List<Long> customerIds;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. Create 10 customers for concurrency race
        customerIds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Long uid = jdbcTemplate.queryForObject(
                    "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                            "VALUES ('1995-01-01', ?, 'hash', 'Customer " + i + "', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                    Long.class, "race_u_" + i + "_" + suffix + "@test.com");
            customerIds.add(uid);
        }

        // 2. Theatre & Auditorium
        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, customerIds.getFirst());

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Gold', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'C', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'C', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId3 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'C', 3, 1, 3, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId4 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'C', 4, 1, 4, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        // 3. Movie, release, projection, schedule, show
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
                .price(new BigDecimal("350.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUsers(customerIds);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(auditoriumId);
        registry.registerSection(sectionId);
        registry.registerSeat(seatId1);
        registry.registerSeat(seatId2);
        registry.registerSeat(seatId3);
        registry.registerSeat(seatId4);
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

    @AfterEach
    void cleanUp() {
        if (registry != null) {
            if (showId != null) {
                registry.registerBookings(jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, showId));
            }
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Concurrency: 10 concurrent threads racing for same seat -> exactly 1 succeeds, 9 fail with 409 Conflict")
    void testConcurrency_singleSeatRace() throws Exception {
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);
        List<HoldResponse> successfulHolds = new java.util.concurrent.CopyOnWriteArrayList<>();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            final Long uid = customerIds.get(i);
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    HoldResponse hold = holdService.acquireHold(showId, uid, List.of(seatId1));
                    successCount.incrementAndGet();
                    successfulHolds.add(hold);
                } catch (SeatUnavailableException e) {
                    conflictCount.incrementAndGet();
                } catch (Exception e) {
                    // unexpected
                }
            }));
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();

        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(9);
        assertThat(successfulHolds).hasSize(1);

        // Winning hold can successfully create a persistent booking
        HoldResponse winner = successfulHolds.getFirst();
        var booking = bookingService.createBooking(
                showId,
                CreateBookingRequest.builder().holdId(winner.getHoldId()).build(),
                winner.getUserId()
        );

        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(bookingSeatRepository.findByShowIdAndSeatStatus(showId, BookingSeatStatus.BOOKED)).hasSize(1);
    }

    @Test
    @DisplayName("Concurrency: Overlapping multi-seat requests -> all-or-nothing atomicity (zero partial locks)")
    void testConcurrency_overlappingSeatSets() throws Exception {
        // Thread A requests {seat1, seat2}
        // Thread B requests {seat2, seat3}
        // Exactly one must acquire seat2; the other must NOT hold partial seats!
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);

        executor.submit(() -> {
            readyLatch.countDown();
            try {
                startLatch.await();
                holdService.acquireHold(showId, customerIds.get(0), List.of(seatId1, seatId2));
                successCount.incrementAndGet();
            } catch (SeatUnavailableException e) {
                conflictCount.incrementAndGet();
            } catch (Exception ignored) {}
        });

        executor.submit(() -> {
            readyLatch.countDown();
            try {
                startLatch.await();
                holdService.acquireHold(showId, customerIds.get(1), List.of(seatId2, seatId3));
                successCount.incrementAndGet();
            } catch (SeatUnavailableException e) {
                conflictCount.incrementAndGet();
            } catch (Exception ignored) {}
        });

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(1);

        // Crucial invariant: if Thread A won, seat3 must NOT be held by Thread B (no orphaned partial lock)
        // If Thread B won, seat1 must NOT be held by Thread A
        ShowInventory inv2 = showInventoryRepository.findByShowIdAndSeatId(showId, seatId2).orElseThrow();
        assertThat(inv2.getStatus()).isEqualTo(ShowInventoryStatus.HELD);

        ShowInventory inv1 = showInventoryRepository.findByShowIdAndSeatId(showId, seatId1).orElseThrow();
        ShowInventory inv3 = showInventoryRepository.findByShowIdAndSeatId(showId, seatId3).orElseThrow();

        if (customerIds.get(0).equals(inv2.getHeldByUserId())) {
            // Thread A won
            assertThat(inv1.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
            assertThat(inv1.getHeldByUserId()).isEqualTo(customerIds.get(0));
            assertThat(inv3.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
            assertThat(inv3.getHeldByUserId()).isNull();
        } else {
            // Thread B won
            assertThat(inv3.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
            assertThat(inv3.getHeldByUserId()).isEqualTo(customerIds.get(1));
            assertThat(inv1.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
            assertThat(inv1.getHeldByUserId()).isNull();
        }
    }
}

