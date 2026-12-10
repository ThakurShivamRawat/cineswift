package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.SeatAvailabilityStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowInventoryService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.model.TicketStatus;
import com.cineswift.ticket.api.service.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class CancellationLifecycleIntegrationTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private TicketService ticketService;

    @Autowired
    private ShowService showService;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private com.cineswift.booking.internal.repository.ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId;
    private Long hostUserId;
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

        userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Cancel User', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "cancel_u_" + suffix + "@test.com");

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Cancel Host', '1234567891', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "cancel_h_" + suffix + "@test.com");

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
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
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
                .price(new BigDecimal("300.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(userId);
        registry.registerUser(hostUserId);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(auditoriumId);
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

    @Test
    @DisplayName("Confirmed booking cancellation marks payment refund REQUIRED, preserves appliedToBooking=true, completes refund, cancels ticket, and frees inventory")
    void confirmedBookingCancellationPreservesAppliedToBookingAndCompletesRefund() {
        // 1. Hold and Booking
        HoldResponse hold = holdService.acquireHold(showId, userId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId);

        // 2. Initiate and Settle Payment
        String key = "KEY-CONF-" + UUID.randomUUID();
        PaymentResponse payInit = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                userId, key);

        PaymentResponse paySettle = paymentService.simulatePaymentOutcome(
                payInit.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId);

        assertThat(paySettle.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(paySettle.isAppliedToBooking()).isTrue();

        // Verify ticket active
        TicketResponse ticket = ticketService.getTicketByBookingId(booking.getBookingId(), userId, false);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ACTIVE);

        // 3. Cancel Booking
        com.cineswift.booking.api.dto.booking.CancelBookingRequest cReq = com.cineswift.booking.api.dto.booking.CancelBookingRequest.builder()
                .cancellationReason("Change of plans")
                .build();
        bookingService.cancelBooking(booking.getBookingId(), cReq, userId, false);

        // 4. Invariant Verification:
        // - Booking is CANCELLED
        BookingResponse cancelledBooking = bookingService.getBookingById(booking.getBookingId());
        assertThat(cancelledBooking.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

        // - Payment: appliedToBooking REMAINS TRUE, refundStatus is COMPLETED
        Payment payment = paymentRepository.findById(payInit.getPaymentId()).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.isAppliedToBooking()).isTrue(); // PRESERVED!
        assertThat(payment.getRefundStatus()).isEqualTo(RefundStatus.COMPLETED);

        // - Ticket is CANCELLED
        TicketResponse cancelledTicket = ticketService.getTicketByBookingId(booking.getBookingId(), userId, false);
        assertThat(cancelledTicket.getStatus()).isEqualTo(TicketStatus.CANCELLED);

        // - ShowInventory is AVAILABLE
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatId1).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
    }

    @Test
    @DisplayName("Show cancellation cancels all bookings, cascades ticket cancellations, and releases inventory")
    void showCancellationCascadesThroughAllBookingsTicketsAndInventory() {
        HoldResponse hold = holdService.acquireHold(showId, userId, List.of(seatId2));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId);

        String key = "KEY-SHOWCANCEL-" + UUID.randomUUID();
        PaymentResponse payInit = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                userId, key);

        paymentService.simulatePaymentOutcome(
                payInit.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId);

        // Cancel the entire show
        showService.cancelShow(showId, hostUserId, false);

        // Verify Booking CANCELLED
        BookingResponse bAfter = bookingService.getBookingById(booking.getBookingId());
        assertThat(bAfter.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

        // Verify Ticket CANCELLED
        TicketResponse tAfter = ticketService.getTicketByBookingId(booking.getBookingId(), userId, false);
        assertThat(tAfter.getStatus()).isEqualTo(TicketStatus.CANCELLED);

        // Verify Payment appliedToBooking=true preserved and refund completed
        Payment pAfter = paymentRepository.findById(payInit.getPaymentId()).orElseThrow();
        assertThat(pAfter.isAppliedToBooking()).isTrue();
        assertThat(pAfter.getRefundStatus()).isEqualTo(RefundStatus.COMPLETED);

        // Verify Inventory AVAILABLE
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatId2).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
    }
}
