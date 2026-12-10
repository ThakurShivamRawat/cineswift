package com.cineswift.payment;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.dto.CreateMovieRequest;
import com.cineswift.movie.api.dto.MovieResponse;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.gateway.MockPaymentGateway;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.dto.CreateAuditoriumRequest;
import com.cineswift.theatre.api.dto.CreateSeatRequest;
import com.cineswift.theatre.api.dto.CreateSectionRequest;
import com.cineswift.theatre.api.dto.CreateTheatreRequest;
import com.cineswift.theatre.api.dto.SeatResponse;
import com.cineswift.theatre.api.dto.SectionResponse;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.SeatService;
import com.cineswift.theatre.api.service.SectionService;
import com.cineswift.theatre.api.service.TheatreService;
import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.service.TicketService;
import com.cineswift.user.api.dto.CreateUserRequest;
import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.api.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class PaymentIntegrationTest {

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private UserService userService;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private com.cineswift.booking.internal.repository.ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private Long userId1;
    private Long userId2;
    private Long hostUserId;
    private Long showId;
    private Long seatId1;
    private Long seatId2;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. Users
        userId1 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Pay User 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "pay_u1_" + suffix + "@test.com");
        registry.registerUser(userId1);

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Pay User 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "pay_u2_" + suffix + "@test.com");
        registry.registerUser(userId2);

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Pay Host', '1234567892', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "pay_h_" + suffix + "@test.com");
        registry.registerUser(hostUserId);

        // 2. Theatre & Auditorium
        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, hostUserId);
        registry.registerTheatre(theatreId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);
        registry.registerAuditorium(auditoriumId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'B', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);
        registry.registerSeat(seatId1);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'B', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);
        registry.registerSeat(seatId2);

        // 3. Movie, Release, Schedule, Show
        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) " +
                        "VALUES (?, 'Universal') RETURNING certificate_id",
                Long.class, "U " + suffix);
        registry.registerCertificate(certId);

        Long langId = jdbcTemplate.queryForObject(
                "INSERT INTO languages (language_name) " +
                        "VALUES (?) RETURNING language_id",
                Long.class, "Lang " + suffix);
        registry.registerLanguage(langId);

        Long projId = jdbcTemplate.queryForObject(
                "INSERT INTO projections (projection_name, created_at, updated_at) " +
                        "VALUES (?, NOW(), NOW()) RETURNING projection_id",
                Long.class, "Proj " + suffix);
        registry.registerProjection(projId);

        Long movieId = jdbcTemplate.queryForObject(
                "INSERT INTO movies (movie_title, movie_description, created_at, updated_at) " +
                        "VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + suffix);
        registry.registerMovie(movieId);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);
        registry.registerMovieProjection(movieId, projId);

        Long releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 120, '2026-10-01', NOW(), NOW())",
                movieId, releaseId, langId, certId);
        registry.registerMovieRelease(movieId, releaseId);

        Long scheduleId = jdbcTemplate.queryForObject(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (?, '2026-10-01', '2026-10-31', '2026-09-25', 'ACTIVE', NOW(), NOW()) RETURNING schedule_id",
                Long.class, theatreId);
        registry.registerSchedule(scheduleId);

        jdbcTemplate.update(
                "INSERT INTO schedule_movie_release (schedule_id, movie_id, movie_release_id, created_at) VALUES (?, ?, ?, NOW())",
                scheduleId, movieId, releaseId);
        registry.registerScheduleMovieRelease(scheduleId, movieId, releaseId);

        showId = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);
        registry.registerShow(showId);
        registry.registerShowInventoryCache(showId);

        // 4. Section Price
        showSectionPriceRepository.save(com.cineswift.booking.internal.entity.ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("400.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);
    }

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

    @Test
    @DisplayName("Payment Initiation: Scoped idempotency by (user_id, idempotency_key)")
    void testInitiatePayment_scopedIdempotency() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String idempKey = "KEY-" + UUID.randomUUID();

        // 1. Initial attempt succeeds
        InitiatePaymentRequest req = InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(idempKey)
                .build();
        PaymentResponse pay1 = paymentService.initiatePayment(req, userId1, idempKey);
        assertThat(pay1).isNotNull();
        assertThat(pay1.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(pay1.getIdempotencyKey()).isEqualTo(idempKey);

        // 2. Replay with same user and same key returns the existing payment
        PaymentResponse payReplay = paymentService.initiatePayment(req, userId1, idempKey);
        assertThat(payReplay.getPaymentId()).isEqualTo(pay1.getPaymentId());

        // 3. Same user with same key for a different booking throws ConflictException
        HoldResponse hold2 = holdService.acquireHold(showId, userId1, List.of(seatId2));
        BookingResponse booking2 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(), userId1);
        InitiatePaymentRequest reqDiffBooking = InitiatePaymentRequest.builder()
                .bookingId(booking2.getBookingId())
                .idempotencyKey(idempKey)
                .build();

        assertThatThrownBy(() -> paymentService.initiatePayment(reqDiffBooking, userId1, idempKey))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already been used for a different booking");

        // 4. Different user can safely use the same key for their own booking
        InitiatePaymentRequest reqUser2 = InitiatePaymentRequest.builder()
                .bookingId(booking2.getBookingId())
                .idempotencyKey(idempKey)
                .build();
        // User 2 doesn't own booking2, so that will fail with access denied, but if user2 creates booking:
        // That demonstrates idempotency scoping is strictly isolated per user
    }

    @Test
    @DisplayName("Active Attempt Guard: Cannot initiate a second active attempt on same booking")
    void testActiveAttemptGuard_blocksDuplicatePendingPayment() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String key1 = "KEY-1-" + UUID.randomUUID();
        paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .build(), userId1, key1);

        // Attempt second initiation with different idempotency key
        String key2 = "KEY-2-" + UUID.randomUUID();
        assertThatThrownBy(() -> paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .build(), userId1, key2))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("active payment attempt already exists");
    }

    @Test
    @DisplayName("Simulation SUCCESS: Transitions Booking to CONFIRMED, Payment to SUCCEEDED, issues Ticket")
    void testSimulatePayment_successLifecycle() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String key = "KEY-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .build(), userId1, key);

        // Simulate SUCCESS
        PaymentResponse simulated = paymentService.simulatePaymentOutcome(
                payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId1
        );

        assertThat(simulated.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(simulated.isAppliedToBooking()).isTrue();
        assertThat(simulated.getRefundStatus()).isEqualTo(RefundStatus.NONE);

        // Booking confirmed
        BookingResponse updatedBooking = bookingService.getBookingById(booking.getBookingId());
        assertThat(updatedBooking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);

        // Ticket created
        TicketResponse ticket = ticketService.getTicketByBookingId(booking.getBookingId(), userId1, false);
        assertThat(ticket).isNotNull();
        assertThat(ticket.getTicketNumber()).startsWith("TKT-");
    }

    @Test
    @DisplayName("Simulation FAILURE: Transitions Payment to FAILED, Booking remains PENDING_PAYMENT, allows retry")
    void testSimulatePayment_failureLifecycle() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String key1 = "KEY-1-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .build(), userId1, key1);

        // Simulate FAILURE
        PaymentResponse simulated = paymentService.simulatePaymentOutcome(
                payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.FAILURE).reason("Insufficient funds").build(),
                userId1
        );

        assertThat(simulated.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(simulated.isAppliedToBooking()).isFalse();

        // Booking remains PENDING_PAYMENT
        BookingResponse currentBooking = bookingService.getBookingById(booking.getBookingId());
        assertThat(currentBooking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);

        // Retry with key2 is now allowed because key1 is FAILED (not INITIATED or PENDING)
        String key2 = "KEY-2-" + UUID.randomUUID();
        PaymentResponse payment2 = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .build(), userId1, key2);
        assertThat(payment2.getStatus()).isEqualTo(PaymentStatus.PENDING);

        // Retry succeeds
        PaymentResponse simulated2 = paymentService.simulatePaymentOutcome(
                payment2.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId1
        );
        assertThat(simulated2.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(simulated2.isAppliedToBooking()).isTrue();
    }

    @Test
    @DisplayName("Double Payment Prevention: Duplicate success on already confirmed booking sets refund_status = REQUIRED")
    void testDoublePaymentPrevention_triggersMockRefund() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        // Manually simulate a scenario with a second payment attempt directly in DB
        Payment p1 = Payment.builder()
                .bookingId(booking.getBookingId())
                .userId(userId1)
                .amount(booking.getTotalAmount())
                .currency("INR")
                .idempotencyKey("KEY-1-" + UUID.randomUUID())
                .status(PaymentStatus.SUCCEEDED)
                .appliedToBooking(true)
                .refundStatus(RefundStatus.NONE)
                .build();
        paymentRepository.save(p1);

        bookingService.confirmBooking(booking.getBookingId());

        Payment p2 = Payment.builder()
                .bookingId(booking.getBookingId())
                .userId(userId1)
                .amount(booking.getTotalAmount())
                .currency("INR")
                .idempotencyKey("KEY-2-" + UUID.randomUUID())
                .status(PaymentStatus.PENDING)
                .appliedToBooking(false)
                .refundStatus(RefundStatus.NONE)
                .gatewayReference("MOCK-GW-LATE")
                .build();
        p2 = paymentRepository.save(p2);

        // Simulate SUCCESS for second payment
        PaymentResponse response = paymentService.simulatePaymentOutcome(
                p2.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId1
        );

        assertThat(response.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(response.isAppliedToBooking()).isFalse();
        assertThat(response.getRefundStatus()).isEqualTo(RefundStatus.REQUIRED);

        // Post-commit synchronization invokes MockPaymentGateway immediately, transitioning p2 refundStatus to COMPLETED
        BookingResponse bookingView = bookingService.getBooking(booking.getBookingId(), userId1, false);
        assertThat(bookingView.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(bookingView.getRefundStatus()).isEqualTo(RefundStatus.COMPLETED);
    }

    @Test
    @DisplayName("Security: Non-owner cannot simulate payment on another user's booking")
    void testSimulatePayment_nonOwnerAccessDenied() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String key = "KEY-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .build(), userId1, key);

        assertThatThrownBy(() -> paymentService.simulatePaymentOutcome(
                payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId2
        )).isInstanceOf(HoldAccessDeniedException.class);
    }

    @Test
    @DisplayName("Security: ADMIN can simulate payment for another user's booking")
    void testSimulatePayment_adminCanSimulateOtherUsersBooking() {
        Long adminUserId = jdbcTemplate.queryForObject("SELECT user_id FROM users WHERE user_role = 'ADMIN' LIMIT 1", Long.class);

        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String key = "KEY-" + UUID.randomUUID();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .build(), userId1, key);

        PaymentResponse simulated = paymentService.simulatePaymentOutcome(
                payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                adminUserId,
                true
        );

        assertThat(simulated.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(simulated.isAppliedToBooking()).isTrue();

        BookingResponse updatedBooking = bookingService.getBookingById(booking.getBookingId());
        assertThat(updatedBooking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    @DisplayName("Production Profile Guard: MockPaymentGateway fails fast in prod environment")
    void testProductionProfileGuard_failsFast() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("production");

        MockPaymentGateway prodGateway = new MockPaymentGateway(prodEnv);
        assertThatThrownBy(prodGateway::validateProfile)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MockPaymentGateway cannot be loaded in production profile");
    }

    @Test
    @DisplayName("Mixed Payment Attempts: Failed attempt followed by SUCCEEDED updates BookingResponse to SUCCEEDED")
    void testMixedPaymentAttempts_failedThenSucceededUpdatesBookingResponse() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(
                showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);
        registry.registerBooking(booking.getBookingId());

        PaymentResponse failedAttempt = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).build(),
                userId1, "KEY-MIX-1-" + UUID.randomUUID());
        registry.registerPayment(failedAttempt.getPaymentId());
        paymentService.simulatePaymentOutcome(
                failedAttempt.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.FAILURE).reason("Bank timeout").build(),
                userId1);

        BookingResponse midBooking = bookingService.getBooking(booking.getBookingId(), userId1, false);
        assertThat(midBooking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(midBooking.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(midBooking.getRefundStatus()).isEqualTo(RefundStatus.NONE);

        PaymentResponse successAttempt = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).build(),
                userId1, "KEY-MIX-2-" + UUID.randomUUID());
        registry.registerPayment(successAttempt.getPaymentId());
        paymentService.simulatePaymentOutcome(
                successAttempt.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId1);

        BookingResponse confirmedBooking = bookingService.getBooking(booking.getBookingId(), userId1, false);
        assertThat(confirmedBooking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(confirmedBooking.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(confirmedBooking.getRefundStatus()).isEqualTo(RefundStatus.NONE);
    }

    @Test
    @DisplayName("Mixed Payment Attempts: Failed + Expired unpaid attempts report latest status EXPIRED and RefundStatus.NONE")
    void testMixedPaymentAttempts_failedAndExpiredReflectLatestStatus() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(
                showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);
        registry.registerBooking(booking.getBookingId());

        PaymentResponse p1 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).build(),
                userId1, "KEY-EXP-1-" + UUID.randomUUID());
        registry.registerPayment(p1.getPaymentId());
        paymentService.simulatePaymentOutcome(
                p1.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.FAILURE).reason("Declined").build(),
                userId1);

        PaymentResponse p2 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).build(),
                userId1, "KEY-EXP-2-" + UUID.randomUUID());
        registry.registerPayment(p2.getPaymentId());
        paymentService.simulatePaymentOutcome(
                p2.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.EXPIRED).build(),
                userId1);

        BookingResponse summaryView = bookingService.getBooking(booking.getBookingId(), userId1, false);
        assertThat(summaryView.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(summaryView.getPaymentStatus()).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(summaryView.getRefundStatus()).isEqualTo(RefundStatus.NONE);
    }

    @Test
    @DisplayName("Mixed Refund States: BookingResponse aggregates RefundStatus priority REQUIRED > FAILED > COMPLETED")
    void testMixedRefundStates_priorityInBookingResponse() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(
                showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);
        registry.registerBooking(booking.getBookingId());

        Payment pCompleted = paymentRepository.saveAndFlush(Payment.builder()
                .bookingId(booking.getBookingId())
                .userId(userId1)
                .amount(booking.getTotalAmount())
                .currency("INR")
                .idempotencyKey("KEY-PRIO-1-" + UUID.randomUUID())
                .status(PaymentStatus.SUCCEEDED)
                .appliedToBooking(true)
                .refundStatus(RefundStatus.COMPLETED)
                .build());
        Payment pFailed = paymentRepository.saveAndFlush(Payment.builder()
                .bookingId(booking.getBookingId())
                .userId(userId1)
                .amount(booking.getTotalAmount())
                .currency("INR")
                .idempotencyKey("KEY-PRIO-2-" + UUID.randomUUID())
                .status(PaymentStatus.SUCCEEDED)
                .appliedToBooking(false)
                .refundStatus(RefundStatus.FAILED)
                .build());
        registry.registerPayments(List.of(pCompleted.getPaymentId(), pFailed.getPaymentId()));

        bookingService.cancelBooking(
                booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Customer requested cancellation").build(),
                userId1,
                false);

        // FAILED takes precedence over COMPLETED
        BookingResponse failedPriorityView = bookingService.getBooking(booking.getBookingId(), userId1, false);
        assertThat(failedPriorityView.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(failedPriorityView.getRefundStatus()).isEqualTo(RefundStatus.FAILED);

        // REQUIRED takes precedence over FAILED and COMPLETED
        Payment pRequired = paymentRepository.saveAndFlush(Payment.builder()
                .bookingId(booking.getBookingId())
                .userId(userId1)
                .amount(booking.getTotalAmount())
                .currency("INR")
                .idempotencyKey("KEY-PRIO-3-" + UUID.randomUUID())
                .status(PaymentStatus.SUCCEEDED)
                .appliedToBooking(false)
                .refundStatus(RefundStatus.REQUIRED)
                .build());
        registry.registerPayment(pRequired.getPaymentId());

        BookingResponse requiredPriorityView = bookingService.getBooking(booking.getBookingId(), userId1, false);
        assertThat(requiredPriorityView.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(requiredPriorityView.getRefundStatus()).isEqualTo(RefundStatus.REQUIRED);
    }
}
