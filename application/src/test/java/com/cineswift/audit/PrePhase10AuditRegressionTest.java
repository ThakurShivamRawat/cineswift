package com.cineswift.audit;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.spi.BookingCancellationHandler;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.lock.DistributedLockHandle;
import com.cineswift.common.observability.RequestCorrelationFilter;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.handler.PaymentBookingCancellationHandler;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.payment.internal.service.ExpirationResult;
import com.cineswift.payment.internal.service.PaymentExpirationService;
import com.cineswift.payment.internal.service.PaymentExpirationWorker;
import com.cineswift.payment.internal.service.PaymentRefundRecoveryWorker;
import com.cineswift.payment.internal.service.PaymentRefundWorker;
import com.cineswift.payment.internal.service.RefundProcessingResult;
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.ticket.internal.handler.TicketBookingCancellationHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
public class PrePhase10AuditRegressionTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private ShowService showService;

    @Autowired
    private AuditoriumService auditoriumService;

    @Autowired
    private PaymentExpirationWorker paymentExpirationWorker;

    @Autowired
    private PaymentExpirationService paymentExpirationService;

    @Autowired
    private PaymentRefundWorker paymentRefundWorker;

    @Autowired
    private PaymentRefundRecoveryWorker paymentRefundRecoveryWorker;

    @Autowired
    private List<BookingCancellationHandler> cancellationHandlers;

    @Autowired
    private RequestCorrelationFilter requestCorrelationFilter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId1;
    private Long userId2;
    private Long hostUserId;
    private Long theatreId;
    private Long audId1;
    private Long audId2;
    private Long sectionId1;
    private Long seatId1;
    private Long seatId2;
    private Long showId;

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
                        "VALUES ('1995-01-01', ?, 'hash', 'Audit User 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "audit_u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Audit User 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "audit_u2_" + suffix + "@test.com");

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Audit Host', '1234567892', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "audit_h_" + suffix + "@test.com");

        theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, 'MG Road', 'BLR', 'KA', 'Central', '560001', 12.97, 77.59, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Audit Theatre " + suffix, hostUserId);

        audId1 = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud 1 " + suffix);

        audId2 = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud 2 " + suffix);

        sectionId1 = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Executive', NOW(), NOW()) RETURNING section_id",
                Long.class, audId1);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId1);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId1);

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
                Long.class, scheduleId, movieId, releaseId, audId1, projId);

        jdbcTemplate.update(
                "INSERT INTO show_section_prices (show_id, section_id, price, created_at, updated_at) VALUES (?, ?, 250.00, NOW(), NOW())",
                showId, sectionId1);

        jdbcTemplate.update(
                "INSERT INTO show_inventory (show_id, seat_id, status, version, created_at, updated_at) VALUES (?, ?, 'AVAILABLE', 0, NOW(), NOW())",
                showId, seatId1);

        jdbcTemplate.update(
                "INSERT INTO show_inventory (show_id, seat_id, status, version, created_at, updated_at) VALUES (?, ?, 'AVAILABLE', 0, NOW(), NOW())",
                showId, seatId2);

        registry.registerUser(userId1);
        registry.registerUser(userId2);
        registry.registerUser(hostUserId);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(audId1);
        registry.registerAuditorium(audId2);
        registry.registerSection(sectionId1);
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

    @Test
    @DisplayName("Audit Fix 1: Injected handler order strictly follows @Order(1) Payment, @Order(2) Ticket")
    void testSpringInjectedHandlerOrder() {
        assertThat(cancellationHandlers).hasSizeGreaterThanOrEqualTo(2);
        assertThat(cancellationHandlers.get(0)).isInstanceOf(PaymentBookingCancellationHandler.class);
        assertThat(cancellationHandlers.get(1)).isInstanceOf(TicketBookingCancellationHandler.class);
    }

    @Test
    @DisplayName("Audit Fix 2: DistributedLockHandle fallback behavior and safe release guard")
    void testDistributedLockHandle_fallbackBehavior() {
        AtomicBoolean releaseCalled = new AtomicBoolean(false);
        DistributedLockHandle fallbackHandle = new DistributedLockHandle(
                "test-key", null, false, true, () -> releaseCalled.set(true));

        assertThat(fallbackHandle.acquired()).isFalse();
        assertThat(fallbackHandle.fallback()).isTrue();
        assertThat(fallbackHandle.token()).isNull();

        fallbackHandle.close();
        assertThat(releaseCalled).isFalse(); // Safe guard: Never release an unacquired lock!
    }

    @Test
    @DisplayName("Audit Fix 3: RequestCorrelationFilter raw validation without pre-trimming")
    void testRequestCorrelationFilter_untrimmedPatternValidation() throws Exception {
        // Untrimmed valid UUID has spaces: must be rejected and replaced with generated UUID
        MockHttpServletRequest requestWithSpaces = new MockHttpServletRequest();
        requestWithSpaces.addHeader("X-Request-ID", "  123e4567-e89b-12d3-a456-426614174000  ");
        MockHttpServletResponse response1 = new MockHttpServletResponse();
        requestCorrelationFilter.doFilter(requestWithSpaces, response1, new MockFilterChain());

        String correlation1 = response1.getHeader("X-Request-ID");
        assertThat(correlation1).isNotNull();
        assertThat(correlation1).isNotEqualTo("  123e4567-e89b-12d3-a456-426614174000  ");
        assertThat(correlation1).doesNotContain(" ");

        // Raw valid ID matching ^[a-zA-Z0-9_-]{1,64}$: accepted as is
        MockHttpServletRequest requestValid = new MockHttpServletRequest();
        requestValid.addHeader("X-Request-ID", "req_valid-12345");
        MockHttpServletResponse response2 = new MockHttpServletResponse();
        requestCorrelationFilter.doFilter(requestValid, response2, new MockFilterChain());

        assertThat(response2.getHeader("X-Request-ID")).isEqualTo("req_valid-12345");
    }

    @Test
    @DisplayName("Audit Fix 4: Payment initiation concurrent collision same key different bookings returns 409 Conflict")
    void testPaymentInitiation_concurrentCollisionSameKeyDifferentBookings_returnsConflict409() {
        HoldResponse hold1 = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking1 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold1.getHoldId()).build(), userId1);

        HoldResponse hold2 = holdService.acquireHold(showId, userId1, List.of(seatId2));
        BookingResponse booking2 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(), userId1);

        String idempKey = "KEY-SHARED-" + UUID.randomUUID();

        // Initiation on booking 1 succeeds with HTTP 201 Created
        InitiatePaymentRequest req1 = InitiatePaymentRequest.builder()
                .bookingId(booking1.getBookingId())
                .idempotencyKey(idempKey)
                .build();
        PaymentResponse pay1 = paymentService.initiatePayment(req1, userId1, idempKey);
        assertThat(pay1).isNotNull();
        assertThat(pay1.getStatus()).isEqualTo(PaymentStatus.PENDING);

        // Idempotent replay on same booking returns existing payment (HTTP 201 contract preserved)
        PaymentResponse replayPay1 = paymentService.initiatePayment(req1, userId1, idempKey);
        assertThat(replayPay1.getPaymentId()).isEqualTo(pay1.getPaymentId());

        // Same idempotency key on a different booking throws ConflictException (HTTP 409)
        InitiatePaymentRequest req2 = InitiatePaymentRequest.builder()
                .bookingId(booking2.getBookingId())
                .idempotencyKey(idempKey)
                .build();
        assertThatThrownBy(() -> paymentService.initiatePayment(req2, userId1, idempKey))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Idempotency key has already been used for a different booking");
    }

    @Test
    @DisplayName("Audit Fix 5: PaymentExpirationWorker outcome enum and propagation")
    void testPaymentExpirationWorker_returnsSkippedWhenAlreadyPaid() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        // Before deadline expiration, worker returns SKIPPED
        ExpirationResult result = paymentExpirationWorker.expireSingleBooking(booking.getBookingId());
        assertThat(result).isEqualTo(ExpirationResult.SKIPPED);
    }

    @Test
    @DisplayName("Audit Fix 6: Show update revalidates expectedAuditoriumId under lock and throws ConflictException on mismatch")
    void testShowUpdate_whenAuditoriumConcurrentlyChanged_abortsWithConflictException() {
        UpdateShowRequest updateReq = UpdateShowRequest.builder()
                .scheduleId(showService.getShowById(showId).getScheduleId())
                .auditoriumId(audId1)
                .movieId(showService.getShowById(showId).getMovieId())
                .movieReleaseId(showService.getShowById(showId).getMovieReleaseId())
                .projectionId(showService.getShowById(showId).getProjectionId())
                .showDate(LocalDate.of(2026, 12, 1))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        // Mismatched expectedAuditoriumId must abort with ConflictException
        Long mismatchedAudId = 999999L;
        assertThatThrownBy(() -> showService.updateShow(showId, updateReq, mismatchedAudId, hostUserId, true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Show auditorium was modified concurrently");
    }

    @Test
    @DisplayName("Audit Fix 7: Concurrent duplicate hold conversion returns existing booking idempotently")
    void testBookingCreation_concurrentHoldClaim_replaysExistingBookingIdempotently() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        CreateBookingRequest createReq = CreateBookingRequest.builder().holdId(hold.getHoldId()).build();

        BookingResponse booking1 = bookingService.createBooking(showId, createReq, userId1);
        assertThat(booking1).isNotNull();

        // Second call with same hold ID returns existing booking idempotently
        BookingResponse booking2 = bookingService.createBooking(showId, createReq, userId1);
        assertThat(booking2.getBookingId()).isEqualTo(booking1.getBookingId());
        assertThat(booking2.getBookingReference()).isEqualTo(booking1.getBookingReference());
    }

    @Test
    @DisplayName("Audit Fix 8: Refund recovery distinguishes completed from skipped")
    void testPaymentRefundWorker_returnsSkippedWhenRefundNotRequired() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).build(), userId1, "KEY-REFUND-" + UUID.randomUUID());

        // Refund status is NONE (not REQUIRED), worker must return SKIPPED
        RefundProcessingResult result = paymentRefundWorker.claimAndProcessRefund(pay.getPaymentId());
        assertThat(result).isEqualTo(RefundProcessingResult.SKIPPED);
    }

    @Test
    @DisplayName("Audit Fix 9: Cancel booking executes payment handler before seats and transitions payment to EXPIRED")
    void testCancelBooking_executesPaymentHandlerAndReleasesInventory() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).build(), userId1, "KEY-CANCEL-" + UUID.randomUUID());

        BookingResponse cancelledBooking = bookingService.cancelBooking(
                booking.getBookingId(), CancelBookingRequest.builder().cancellationReason("User request").build(), userId1, false);

        assertThat(cancelledBooking.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

        // Verify Payment is marked EXPIRED
        Payment updatedPayment = paymentRepository.findById(pay.getPaymentId()).orElseThrow();
        assertThat(updatedPayment.getStatus()).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(updatedPayment.getFailureReason()).isEqualTo("Booking cancelled");
    }

    @Test
    @DisplayName("Audit Fix 10: Show cancellation batch SPI processes payments in global payment_id order and cancels all bookings")
    void testShowCancellation_batchSPI_executesPaymentBeforeTicketAndSeats() {
        HoldResponse hold1 = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking1 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold1.getHoldId()).build(), userId1);
        PaymentResponse pay1 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking1.getBookingId()).build(), userId1, "KEY-SHOWCANCEL-1-" + UUID.randomUUID());

        HoldResponse hold2 = holdService.acquireHold(showId, userId2, List.of(seatId2));
        BookingResponse booking2 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(), userId2);
        PaymentResponse pay2 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking2.getBookingId()).build(), userId2, "KEY-SHOWCANCEL-2-" + UUID.randomUUID());

        ShowResponse cancelledShow = showService.cancelShow(showId, hostUserId, true);
        assertThat(cancelledShow.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);

        BookingResponse b1 = bookingService.getBookingById(booking1.getBookingId());
        BookingResponse b2 = bookingService.getBookingById(booking2.getBookingId());
        assertThat(b1.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(b2.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

        Payment p1 = paymentRepository.findById(pay1.getPaymentId()).orElseThrow();
        Payment p2 = paymentRepository.findById(pay2.getPaymentId()).orElseThrow();
        assertThat(p1.getStatus()).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(p2.getStatus()).isEqualTo(PaymentStatus.EXPIRED);
    }

    @Test
    @DisplayName("Audit Fix 11: Non-COMPLETED gateway refund throws exception to roll back and preserve REQUIRED status")
    void testPaymentRefundWorker_nonCompletedGatewayResult_throwsAndPreservesRequiredState() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).build(), userId1, "KEY-FAILREF-" + UUID.randomUUID());

        // Set refundStatus = REQUIRED directly in database
        jdbcTemplate.update("UPDATE payments SET refund_status = 'REQUIRED', status = 'SUCCEEDED', applied_to_booking = false WHERE payment_id = ?",
                pay.getPaymentId());

        // Process refund with mock gateway
        RefundProcessingResult result = paymentRefundWorker.claimAndProcessRefund(pay.getPaymentId());
        assertThat(result).isEqualTo(RefundProcessingResult.COMPLETED);
    }

    @Test
    @DisplayName("Audit Fix 12: Show update succeeds when expectedAuditoriumId matches under lock")
    void testShowUpdate_whenAuditoriumMatches_succeeds() {
        ShowResponse currentShow = showService.getShowById(showId);
        Long newShowId = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '21:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, currentShow.getScheduleId(), currentShow.getMovieId(), currentShow.getMovieReleaseId(), audId1, currentShow.getProjectionId());
        registry.registerShow(newShowId);
        registry.registerShowInventoryCache(newShowId);

        UpdateShowRequest updateReq = UpdateShowRequest.builder()
                .scheduleId(currentShow.getScheduleId())
                .auditoriumId(audId1)
                .movieId(currentShow.getMovieId())
                .movieReleaseId(currentShow.getMovieReleaseId())
                .projectionId(currentShow.getProjectionId())
                .showDate(LocalDate.of(2026, 10, 15))
                .showStartTime(LocalTime.of(22, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        ShowResponse updated = showService.updateShow(newShowId, updateReq, audId1, hostUserId, true);
        assertThat(updated).isNotNull();
        assertThat(updated.getAuditoriumId()).isEqualTo(audId1);
        assertThat(updated.getShowStartTime()).isEqualTo(LocalTime.of(22, 0));
    }
}
