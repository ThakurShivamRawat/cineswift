package com.cineswift.payment;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class PaymentConcurrencyIntegrationTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private com.cineswift.booking.internal.repository.ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId1;
    private Long userId2;
    private Long showId;
    private Long seatId1;
    private Long seatId2;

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
                        "VALUES ('1995-01-01', ?, 'hash', 'Conc User 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "pconc_u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Conc User 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "pconc_u2_" + suffix + "@test.com");

        Long hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Conc Host', '1234567892', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "pconc_h_" + suffix + "@test.com");

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES ('Conc Theatre', 'Addr', 'City', 'State', 'Loc', '123456', 12.0, 77.0, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, hostUserId);

        Long audId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, 'Aud 1', 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Standard', NOW(), NOW()) RETURNING section_id",
                Long.class, audId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        // 3. Movie, Release, Schedule, Show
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-20', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, audId, projId);

        showSectionPriceRepository.save(com.cineswift.booking.internal.entity.ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("250.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, audId);

        registry.registerUser(userId1);
        registry.registerUser(userId2);
        registry.registerUser(hostUserId);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(audId);
        registry.registerSection(sectionId);
        registry.registerSeat(seatId1);
        registry.registerSeat(seatId2);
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

    private Long createTestBooking(Long userId, Long seatId) {
        HoldResponse hold = holdService.acquireHold(showId, userId, List.of(seatId));
        CreateBookingRequest bReq = CreateBookingRequest.builder()
                .holdId(hold.getHoldId())
                .build();
        BookingResponse booking = bookingService.createBooking(showId, bReq, userId);
        return booking.getBookingId();
    }

    @Test
    @DisplayName("Concurrent initiatePayment with identical idempotency key resolves idempotently without error")
    void concurrentInitiatePaymentIdenticalKeyIdempotent() throws Exception {
        Long bookingId = createTestBooking(userId1, seatId1);
        String idempotencyKey = "IDEM-CONC-" + UUID.randomUUID();

        int threads = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<PaymentResponse>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                startLatch.await();
                return paymentService.initiatePayment(
                        InitiatePaymentRequest.builder()
                                .bookingId(bookingId)
                                .idempotencyKey(idempotencyKey)
                                .build(),
                        userId1,
                        idempotencyKey
                );
            }));
        }

        startLatch.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        // All concurrent calls with identical key must return the exact same payment ID
        Long expectedPaymentId = null;
        for (Future<PaymentResponse> f : futures) {
            PaymentResponse res = f.get();
            assertThat(res).isNotNull();
            assertThat(res.getStatus()).isEqualTo(PaymentStatus.PENDING);
            if (expectedPaymentId == null) {
                expectedPaymentId = res.getPaymentId();
            } else {
                assertThat(res.getPaymentId()).isEqualTo(expectedPaymentId);
            }
        }
    }

    @Test
    @DisplayName("Concurrent initiatePayment with distinct keys for same booking allows exactly one active payment (others 409 Conflict)")
    void concurrentInitiatePaymentDistinctKeysSingleActive() throws Exception {
        Long bookingId = createTestBooking(userId1, seatId1);

        int threads = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final String key = "DIST-KEY-" + i + "-" + UUID.randomUUID();
            futures.add(executor.submit(() -> {
                startLatch.await();
                try {
                    return paymentService.initiatePayment(
                            InitiatePaymentRequest.builder()
                                    .bookingId(bookingId)
                                    .idempotencyKey(key)
                                    .build(),
                            userId1,
                            key
                    );
                } catch (Exception e) {
                    return e;
                }
            }));
        }

        startLatch.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        int successCount = 0;
        int conflictCount = 0;
        for (Future<Object> f : futures) {
            Object result = f.get();
            if (result instanceof PaymentResponse) {
                successCount++;
            } else if (result instanceof ConflictException) {
                conflictCount++;
            }
        }

        assertThat(successCount).isEqualTo(1);
        assertThat(conflictCount).isEqualTo(threads - 1);
    }

    @Test
    @DisplayName("Idempotency key collision across different bookings immediately throws 409 Conflict")
    void idempotencyKeyCollisionAcrossDifferentBookingsThrowsConflict() {
        Long booking1 = createTestBooking(userId1, seatId1);
        Long booking2 = createTestBooking(userId1, seatId2);

        String sharedKey = "SHARED-KEY-" + UUID.randomUUID();

        // 1. First booking uses key successfully
        PaymentResponse res1 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder()
                        .bookingId(booking1)
                        .idempotencyKey(sharedKey)
                        .build(),
                userId1,
                sharedKey
        );
        assertThat(res1).isNotNull();

        // 2. Second booking attempts to reuse the same idempotency key
        assertThatThrownBy(() -> paymentService.initiatePayment(
                InitiatePaymentRequest.builder()
                        .bookingId(booking2)
                        .idempotencyKey(sharedKey)
                        .build(),
                userId1,
                sharedKey
        ))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Idempotency key has already been used for a different booking");
    }
}

