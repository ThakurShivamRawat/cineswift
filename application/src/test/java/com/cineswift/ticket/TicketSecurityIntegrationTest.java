package com.cineswift.ticket;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.dto.TicketVerifyResponse;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TicketSecurityIntegrationTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private TicketService ticketService;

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
                        "VALUES ('1995-01-01', ?, 'hash', 'Ticket User 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "tsec_u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Ticket User 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "tsec_u2_" + suffix + "@test.com");

        Long hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Ticket Host', '1234567892', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "tsec_h_" + suffix + "@test.com");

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

        registry.registerUser(userId1);
        registry.registerUser(userId2);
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
    @DisplayName("PDF Download Security: Cancelled booking rejects PDF download with ConflictException")
    void cancelledBookingRejectsPdfDownload() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String key = "KEY-PDFSEC-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                userId1, key);
        paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId1);

        // Before cancellation, PDF generates successfully
        byte[] pdfBytes = ticketService.generateTicketPdf(booking.getBookingId(), userId1, false);
        assertThat(pdfBytes).isNotEmpty();

        // Cancel the booking
        bookingService.cancelBooking(
                booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Cancelled").build(),
                userId1,
                false
        );

        // After cancellation, PDF generation throws ConflictException
        assertThatThrownBy(() -> ticketService.generateTicketPdf(booking.getBookingId(), userId1, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("cancelled and cannot be generated");
    }

    @Test
    @DisplayName("Ticket Verification Security: Public verification of cancelled ticket reports valid=false and status=CANCELLED")
    void verifyCancelledTicketReportsInvalidAndCancelled() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String key = "KEY-VERIFYSEC-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                userId1, key);
        paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId1);

        TicketResponse ticket = ticketService.getTicketByBookingId(booking.getBookingId(), userId1, false);

        // Before cancellation: valid = true, status = ACTIVE
        TicketVerifyResponse vBefore = ticketService.verifyTicket(ticket.getTicketNumber());
        assertThat(vBefore.isValid()).isTrue();
        assertThat(vBefore.getTicketStatus()).isEqualTo(TicketStatus.ACTIVE);

        // Cancel booking
        bookingService.cancelBooking(
                booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Cancelled").build(),
                userId1,
                false
        );

        // After cancellation: valid = false, status = CANCELLED
        TicketVerifyResponse vAfter = ticketService.verifyTicket(ticket.getTicketNumber());
        assertThat(vAfter.isValid()).isFalse();
        assertThat(vAfter.getTicketStatus()).isEqualTo(TicketStatus.CANCELLED);
    }

    @Test
    @DisplayName("PDF Download Security: Non-owner user cannot download ticket PDF")
    void nonOwnerCannotDownloadTicketPdf() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);

        String key = "KEY-NONOWNER-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                userId1, key);
        paymentService.simulatePaymentOutcome(
                pay.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(),
                userId1);

        // User 2 tries to download User 1's ticket PDF
        assertThatThrownBy(() -> ticketService.generateTicketPdf(booking.getBookingId(), userId2, false))
                .isInstanceOf(HoldAccessDeniedException.class)
                .hasMessageContaining("does not belong to authenticated user");
    }
}

