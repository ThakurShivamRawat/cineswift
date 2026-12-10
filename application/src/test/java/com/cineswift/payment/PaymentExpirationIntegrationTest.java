package com.cineswift.payment;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.payment.internal.service.ExpirationResult;
import com.cineswift.payment.internal.service.PaymentExpirationService;
import com.cineswift.payment.internal.service.PaymentExpirationWorker;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class PaymentExpirationIntegrationTest {

    @Autowired
    private PaymentExpirationService paymentExpirationService;

    @Autowired
    private PaymentExpirationWorker paymentExpirationWorker;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private Long userId1;
    private Long userId2;
    private Long hostUserId;
    private Long showId;
    private Long seatId1;
    private Long seatId2;
    private Long seatId3;

    @AfterEach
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

        // 1. Users
        userId1 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Exp Cust 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "exp_u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Exp Cust 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "exp_u2_" + suffix + "@test.com");

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Exp Host', '1234567892', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "exp_h_" + suffix + "@test.com");

        // 2. Theatre & Auditorium
        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, hostUserId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'B', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'B', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId3 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'B', 3, 1, 3, NOW(), NOW()) RETURNING seat_id",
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        // 4. Section Price & Show Inventory
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("300.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(userId1);
        registry.registerUser(userId2);
        registry.registerUser(hostUserId);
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
    @DisplayName("Expiration Worker: Cancels expired pending booking and frees show_inventory")
    void testExpirationWorker_cancelsExpiredBookingAndFreesInventory() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String idempKey = "KEY-EXP-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(idempKey)
                .build(), userId1, idempKey);

        // Force paymentDeadline into the past in PostgreSQL
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant().minusSeconds(120)),
                booking.getBookingId());

        // Run batch expiration worker
        int expiredCount = paymentExpirationService.expirePendingBookingsBatch(50);
        assertThat(expiredCount).isGreaterThanOrEqualTo(1);

        // Verify booking cancelled
        BookingResponse updatedBooking = bookingService.getBookingById(booking.getBookingId());
        assertThat(updatedBooking.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(updatedBooking.getCancellationReason()).isEqualTo("Payment deadline expired");

        // Verify payment marked EXPIRED
        Payment updatedPayment = paymentRepository.findById(payment.getPaymentId()).orElseThrow();
        assertThat(updatedPayment.getStatus()).isEqualTo(PaymentStatus.EXPIRED);

        // Verify inventory row is back to AVAILABLE
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1)).getFirst();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv.getHoldId()).isNull();

        // Customer 2 can now hold and book the seat
        HoldResponse hold2 = holdService.acquireHold(showId, userId2, List.of(seatId1));
        assertThat(hold2).isNotNull();
        BookingResponse booking2 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(), userId2);
        assertThat(booking2.getBookingId()).isNotNull();
    }

    @Test
    @DisplayName("Late Payment Compensation: Late success does NOT steal seats, triggers refund")
    void testLatePayment_doesNotStealSeatsAndTriggersRefund() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String idempKey = "KEY-LATE-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(idempKey)
                .build(), userId1, idempKey);

        // Booking expires
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant().minusSeconds(60)),
                booking.getBookingId());
        paymentExpirationService.expirePendingBookingsBatch(50);

        // Customer 2 immediately books the released seat and confirms payment
        HoldResponse hold2 = holdService.acquireHold(showId, userId2, List.of(seatId1));
        BookingResponse booking2 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(), userId2);
        String cust2Key = "KEY-CUST2-" + UUID.randomUUID();
        paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking2.getBookingId())
                .idempotencyKey(cust2Key)
                .build(), userId2, cust2Key);
        bookingService.confirmBooking(booking2.getBookingId());

        // Now Customer 1's late payment returns SUCCESS
        PaymentResponse lateResult = paymentService.simulatePaymentOutcome(
                payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId1
        );

        // Late payment is recorded as SUCCEEDED, but applied_to_booking = FALSE, refund_status = REQUIRED
        assertThat(lateResult.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(lateResult.isAppliedToBooking()).isFalse();
        assertThat(lateResult.getRefundStatus()).isEqualTo(RefundStatus.REQUIRED);

        // Customer 2's booking and seats are unaffected and remain CONFIRMED!
        BookingResponse cust2Booking = bookingService.getBookingById(booking2.getBookingId());
        assertThat(cust2Booking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    // =========================================================================
    // 1.1 Exact Deadline Boundary Tests: Payment Initiation Path
    // =========================================================================

    @Test
    @DisplayName("Boundary: Payment initiation immediately BEFORE deadline remains eligible")
    void paymentInitiation_immediatelyBeforeDeadline_remainsEligible() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        // Set deadline 10 seconds in future
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant().plusSeconds(10)), booking.getBookingId());

        String idempKey = "KEY-BEFORE-" + UUID.randomUUID();
        PaymentResponse response = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(idempKey)
                .build(), userId1, idempKey);

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isIn(PaymentStatus.INITIATED, PaymentStatus.PENDING);
    }

    @Test
    @DisplayName("Boundary: Payment initiation EXACTLY AT deadline is rejected with 409 Conflict")
    void paymentInitiation_exactlyAtDeadline_isRejectedWithConflict() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        // Set deadline exactly at current clock instant
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant()), booking.getBookingId());

        String idempKey = "KEY-EXACT-" + UUID.randomUUID();
        assertThatThrownBy(() -> paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(idempKey)
                .build(), userId1, idempKey))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Payment deadline has expired");
    }

    @Test
    @DisplayName("Boundary: Payment initiation immediately AFTER deadline is rejected with 409 Conflict")
    void paymentInitiation_afterDeadline_isRejectedWithConflict() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        // Set deadline 5 seconds in the past
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant().minusSeconds(5)), booking.getBookingId());

        String idempKey = "KEY-AFTER-" + UUID.randomUUID();
        assertThatThrownBy(() -> paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(idempKey)
                .build(), userId1, idempKey))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Payment deadline has expired");
    }

    // =========================================================================
    // 1.1 Exact Deadline Boundary Tests: Payment Expiration Job Path
    // =========================================================================

    @Test
    @DisplayName("Boundary: Expiration job immediately BEFORE deadline skips booking")
    void expirationWorker_immediatelyBeforeDeadline_isSkipped() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        // Set deadline 15 seconds in future
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant().plusSeconds(15)), booking.getBookingId());

        paymentExpirationService.expirePendingBookingsBatch(50);

        BookingResponse recheck = bookingService.getBookingById(booking.getBookingId());
        assertThat(recheck.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    @DisplayName("Boundary: Expiration job EXACTLY AT deadline expires booking")
    void expirationWorker_exactlyAtDeadline_isExpired() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        // Set deadline exactly at current clock instant
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant()), booking.getBookingId());

        int expired = paymentExpirationService.expirePendingBookingsBatch(50);
        assertThat(expired).isGreaterThanOrEqualTo(1);

        BookingResponse recheck = bookingService.getBookingById(booking.getBookingId());
        assertThat(recheck.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(recheck.getCancellationReason()).isEqualTo("Payment deadline expired");
    }

    @Test
    @DisplayName("Boundary: Expiration job immediately AFTER deadline expires booking")
    void expirationWorker_afterDeadline_isExpired() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        // Set deadline 15 seconds in past
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant().minusSeconds(15)), booking.getBookingId());

        int expired = paymentExpirationService.expirePendingBookingsBatch(50);
        assertThat(expired).isGreaterThanOrEqualTo(1);

        BookingResponse recheck = bookingService.getBookingById(booking.getBookingId());
        assertThat(recheck.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(recheck.getCancellationReason()).isEqualTo("Payment deadline expired");
    }

    // =========================================================================
    // 1.3 & 1.4 Locking, Isolation, Concurrency & Recovery Tests
    // =========================================================================

    @Test
    @DisplayName("Isolation: Applied successful payment prevents booking expiration")
    void expirationWorker_appliedSuccessfulPayment_preventsExpiration() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String idempKey = "KEY-APPLIED-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(idempKey)
                .build(), userId1, idempKey);

        paymentService.simulatePaymentOutcome(payment.getPaymentId(), SimulatePaymentRequest.builder()
                .outcome(PaymentOutcome.SUCCESS)
                .build(), userId1, false);

        // Manually adjust deadline to past to verify lock re-check protects applied payments
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant().minusSeconds(60)), booking.getBookingId());

        paymentExpirationService.expirePendingBookingsBatch(50);

        BookingResponse recheck = bookingService.getBookingById(booking.getBookingId());
        assertThat(recheck.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Concurrency: Two concurrent workers cannot expire the same booking twice")
    void expirationWorker_concurrentWorkers_cannotExpireSameBookingTwice() throws Exception {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id = ?",
                Timestamp.from(clock.instant().minusSeconds(60)), booking.getBookingId());

        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<ExpirationResult>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                startLatch.await();
                return paymentExpirationWorker.expireSingleBooking(booking.getBookingId());
            }));
        }

        startLatch.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        int expiredCount = 0;
        int skippedCount = 0;
        for (Future<ExpirationResult> f : futures) {
            ExpirationResult res = f.get();
            if (res == ExpirationResult.EXPIRED) {
                expiredCount++;
            } else if (res == ExpirationResult.SKIPPED) {
                skippedCount++;
            }
        }

        // Exactly one worker must succeed in expiring; the other must gracefully skip under lock recheck
        assertThat(expiredCount).isEqualTo(1);
        assertThat(skippedCount).isEqualTo(1);

        BookingResponse recheck = bookingService.getBookingById(booking.getBookingId());
        assertThat(recheck.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    @DisplayName("Fault Tolerance: One failing candidate does not block subsequent candidates, and is retried successfully")
    void expirationWorker_failureIsolationAndSubsequentRecovery() {
        // Candidate 1 on seatId1
        HoldResponse hold1 = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking1 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold1.getHoldId()).build(), userId1);

        // Candidate 2 on seatId2
        HoldResponse hold2 = holdService.acquireHold(showId, userId2, List.of(seatId2));
        BookingResponse booking2 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(), userId2);

        // Both deadlines in past
        jdbcTemplate.update("UPDATE bookings SET payment_deadline = ? WHERE booking_id IN (?, ?)",
                Timestamp.from(clock.instant().minusSeconds(60)), booking1.getBookingId(), booking2.getBookingId());

        // Sabotage Candidate 1: install a temporary trigger to simulate a database failure during Candidate 1 update
        jdbcTemplate.execute("""
            CREATE OR REPLACE FUNCTION fail_candidate1_cancellation() RETURNS trigger AS $$
            BEGIN
                IF NEW.booking_id = """ + booking1.getBookingId() + """
                 THEN
                    RAISE EXCEPTION 'Simulated failure during candidate 1 cancellation';
                END IF;
                RETURN NEW;
            END;
            $$ LANGUAGE plpgsql;
            CREATE TRIGGER trg_fail_candidate1
            BEFORE UPDATE ON bookings
            FOR EACH ROW
            EXECUTE FUNCTION fail_candidate1_cancellation();
        """);

        try {
            // Execute batch expiration: candidate 1 fails, candidate 2 must still be processed and expired!
            paymentExpirationService.expirePendingBookingsBatch(50);

            // Verify Candidate 2 succeeded despite Candidate 1's failure
            BookingResponse recheck2 = bookingService.getBookingById(booking2.getBookingId());
            assertThat(recheck2.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

            // Verify Candidate 1 rolled back completely and remains PENDING_PAYMENT
            BookingResponse recheck1 = bookingService.getBookingById(booking1.getBookingId());
            assertThat(recheck1.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        } finally {
            // Repair Candidate 1: drop failure trigger
            jdbcTemplate.execute("""
                DROP TRIGGER IF EXISTS trg_fail_candidate1 ON bookings;
                DROP FUNCTION IF EXISTS fail_candidate1_cancellation();
            """);
        }

        // Subsequent sweep: Candidate 1 is recovered and expired cleanly
        int secondSweepExpired = paymentExpirationService.expirePendingBookingsBatch(50);
        assertThat(secondSweepExpired).isGreaterThanOrEqualTo(1);

        BookingResponse repairedRecheck1 = bookingService.getBookingById(booking1.getBookingId());
        assertThat(repairedRecheck1.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(repairedRecheck1.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(repairedRecheck1.getCancellationReason()).isEqualTo("Payment deadline expired");
    }
}
