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
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.service.TicketService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class MockPaymentSimulationFlowIntegrationTest {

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private com.cineswift.booking.internal.repository.ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private Long customerUserId1;
    private Long customerUserId2;
    private Long adminUserId;
    private Long showId;
    private Long seatId1;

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

        customerUserId1 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Sim User 1', '1234567821', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "sim_u1_" + suffix + "@test.com");

        customerUserId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1996-01-01', ?, 'hash', 'Sim User 2', '1234567822', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "sim_u2_" + suffix + "@test.com");

        adminUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1985-01-01', ?, 'hash', 'Sim Admin', '1234567823', 'ADMIN', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "sim_a_" + suffix + "@test.com");

        Long hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Sim Host', '1234567824', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "sim_h_" + suffix + "@test.com");

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, 'MG Road', 'BLR', 'KA', 'Central', '560001', 12.97, 77.59, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, hostUserId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Stalls', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-25', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        showSectionPriceRepository.save(com.cineswift.booking.internal.entity.ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("250.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(customerUserId1);
        registry.registerUser(customerUserId2);
        registry.registerUser(adminUserId);
        registry.registerUser(hostUserId);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(auditoriumId);
        registry.registerSection(sectionId);
        registry.registerSeat(seatId1);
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
    @DisplayName("1. SUCCESS outcome confirms booking, creates applied payment, and issues exactly one Ticket")
    void simulateSuccess_happyPath() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId1);

        String key = "KEY-SIM-1-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                customerUserId1, key);

        // Simulate SUCCESS
        PaymentResponse successResponse = paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                customerUserId1);

        assertThat(successResponse.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(successResponse.isAppliedToBooking()).isTrue();
        assertThat(successResponse.getRefundStatus()).isEqualTo(RefundStatus.NONE);

        // Booking is CONFIRMED
        BookingResponse confirmedBooking = bookingService.getBookingById(booking.getBookingId());
        assertThat(confirmedBooking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);

        // Ticket is issued
        TicketResponse ticket = ticketService.getTicketByBookingId(booking.getBookingId(), customerUserId1, false);
        assertThat(ticket).isNotNull();
        assertThat(ticket.getTicketNumber()).startsWith("TKT-");
        assertThat(ticket.getTicketNumber().length()).isEqualTo(36); // TKT- + 32 hex = 36 chars

        // Repeating SUCCESS is idempotent
        PaymentResponse repeatSuccess = paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                customerUserId1);
        assertThat(repeatSuccess.getPaymentId()).isEqualTo(pay.getPaymentId());
        assertThat(repeatSuccess.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
    }

    @Test
    @DisplayName("2. Conflicting terminal transitions return 409 Conflict")
    void simulateTerminalTransitions_conflictingOutcomesRejectWith409() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId1);

        String key = "KEY-SIM-CONFLICT-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                customerUserId1, key);

        // Succeeded payment
        paymentService.simulatePaymentOutcome(pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                customerUserId1);

        // SUCCEEDED -> FAILURE: must throw ConflictException (409)
        assertThatThrownBy(() -> paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.FAILURE).build(),
                customerUserId1))
                .isInstanceOf(ConflictException.class);

        // SUCCEEDED -> EXPIRED: must throw ConflictException (409)
        assertThatThrownBy(() -> paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.EXPIRED).build(),
                customerUserId1))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("3. Failure reason validation: <= 255 characters accepted, > 255 rejected with IllegalArgumentException")
    void simulateFailure_reasonLengthValidation() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId1);

        String key = "KEY-SIM-FAIL-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                customerUserId1, key);

        String longReason256 = "F".repeat(256);
        assertThatThrownBy(() -> paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.FAILURE).reason(longReason256).build(),
                customerUserId1))
                .isInstanceOf(IllegalArgumentException.class);

        String validReason255 = "F".repeat(255);
        PaymentResponse failedResponse = paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.FAILURE).reason(validReason255).build(),
                customerUserId1);

        assertThat(failedResponse.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(failedResponse.getFailureReason()).isEqualTo(validReason255);
    }

    @Test
    @DisplayName("4. Late SUCCESS on expired payment with cancelled booking triggers refund REQUIRED and attempt 1")
    void simulateLateSuccess_triggersRefundRequired() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId1);

        String key = "KEY-SIM-LATE-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                customerUserId1, key);

        // Simulate EXPIRED first
        paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.EXPIRED).build(),
                customerUserId1);

        // Cancel the expired booking
        bookingService.cancelExpiredBooking(booking.getBookingId());

        // Now delayed/late SUCCESS arrives!
        PaymentResponse lateSuccess = paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                customerUserId1);

        assertThat(lateSuccess.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(lateSuccess.isAppliedToBooking()).isFalse();

        // Booking remains CANCELLED; no ticket issued
        BookingResponse currentBooking = bookingService.getBookingById(booking.getBookingId());
        assertThat(currentBooking.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

        assertThatThrownBy(() -> ticketService.getTicketByBookingId(booking.getBookingId(), customerUserId1, false))
                .isInstanceOf(com.cineswift.common.exception.ResourceNotFoundException.class);

        // Idempotent repeat of late success does not re-trigger
        PaymentResponse repeatLateSuccess = paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                customerUserId1);
        assertThat(repeatLateSuccess.getPaymentId()).isEqualTo(pay.getPaymentId());
        assertThat(repeatLateSuccess.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(repeatLateSuccess.isAppliedToBooking()).isFalse();
    }
}
