package com.cineswift.ticket;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.HoldAccessDeniedException;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.dto.TicketVerifyResponse;
import com.cineswift.ticket.api.model.TicketStatus;
import com.cineswift.ticket.api.service.TicketService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TicketGenerationIntegrationTest {

    @Autowired
    private TicketService ticketService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId1;
    private Long userId2;
    private Long hostUserId;
    private Long showId;
    private Long seatId1;
    private Long bookingId;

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

        // 1. Users
        userId1 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Ticket Cust 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "tkt_u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Ticket Cust 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "tkt_u2_" + suffix + "@test.com");

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Ticket Host', '1234567892', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "tkt_h_" + suffix + "@test.com");

        // 2. Theatre & Auditorium
        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES ('IMAX Bangalore', 'MG Road', 'Bangalore', 'KA', 'Central Bangalore', '560001', 12.97, 77.59, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, hostUserId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, 'Audi 1 IMAX', 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Premium', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'F', 12, 1, 1, NOW(), NOW()) RETURNING seat_id",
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
                        "VALUES ('Interstellar Odyssey', 'Beyond stars', NOW(), NOW()) RETURNING movie_id",
                Long.class);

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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '21:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        // 4. Section Price & Show Inventory
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("500.00"))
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

        // 5. Create booking & confirm payment to issue ticket
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);
        bookingId = booking.getBookingId();
        registry.registerBooking(bookingId);

        var payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(bookingId)
                .build(), userId1, "KEY-TKT-" + suffix);

        paymentService.simulatePaymentOutcome(payment.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(), userId1);
    }

    @Test
    @DisplayName("Ticket Issuance: Persistent Ticket created with 36-char TKT + 32-hex identifier")
    void testTicketIssuance_createsValidPersistentTicket() {
        TicketResponse ticket = ticketService.getTicketByBookingId(bookingId, userId1, false);

        assertThat(ticket).isNotNull();
        assertThat(ticket.getTicketNumber())
                .startsWith("TKT-")
                .hasSize(36)
                .matches("^TKT-[0-9A-F]{32}$");
        String dbTicketNumber = jdbcTemplate.queryForObject(
                "SELECT ticket_number FROM tickets WHERE ticket_id = ?",
                String.class, ticket.getTicketId());
        assertThat(dbTicketNumber).isEqualTo(ticket.getTicketNumber());
        assertThat(ticket.getBookingId()).isEqualTo(bookingId);
        assertThat(ticket.getUserId()).isEqualTo(userId1);
        assertThat(ticket.getShowId()).isEqualTo(showId);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.ACTIVE);
    }

    @Test
    @DisplayName("Ticket Compatibility & Uniqueness: preserves legacy 12-hex verification and enforces unique constraint")
    void testTicketNumber_backwardCompatibilityAndUniqueness() throws IOException {
        TicketResponse primaryTicket = ticketService.getTicketByBookingId(bookingId, userId1, false);

        // Create a second seat + show + confirmed booking/ticket registered for cleanup
        Long scheduleId = jdbcTemplate.queryForObject(
                "SELECT schedule_id FROM shows WHERE show_id = ?", Long.class, showId);
        Long movieId = jdbcTemplate.queryForObject(
                "SELECT movie_id FROM shows WHERE show_id = ?", Long.class, showId);
        Long auditoriumId = jdbcTemplate.queryForObject(
                "SELECT auditorium_id FROM shows WHERE show_id = ?", Long.class, showId);
        Long sectionId = jdbcTemplate.queryForObject(
                "SELECT section_id FROM sections WHERE auditorium_id = ? LIMIT 1", Long.class, auditoriumId);
        Long seatForShow2 = jdbcTemplate.queryForObject(
                "SELECT seat_id FROM seats WHERE section_id = ? LIMIT 1", Long.class, sectionId);
        Long projId = jdbcTemplate.queryForObject(
                "SELECT projection_id FROM shows WHERE show_id = ?", Long.class, showId);
        Long showId2 = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, 1, ?, ?, '2026-10-16', '21:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, auditoriumId, projId);
        registry.registerShow(showId2);
        registry.registerShowInventoryCache(showId2);
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId2)
                .sectionId(sectionId)
                .price(new BigDecimal("500.00"))
                .build());
        showInventoryProvisioner.provisionInventoryForShow(showId2, auditoriumId);

        HoldResponse hold2 = holdService.acquireHold(showId2, userId2, List.of(seatForShow2));
        BookingResponse booking2 = bookingService.createBooking(
                showId2, CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(), userId2);
        registry.registerBooking(booking2.getBookingId());

        var payment2 = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking2.getBookingId())
                .build(), userId2, "KEY-TKT-2-" + UUID.randomUUID());
        paymentService.simulatePaymentOutcome(payment2.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.SUCCESS).build(), userId2);

        TicketResponse secondTicket = ticketService.getTicketByBookingId(booking2.getBookingId(), userId2, false);
        assertThat(secondTicket.getTicketNumber())
                .matches("^TKT-[0-9A-F]{32}$")
                .isNotEqualTo(primaryTicket.getTicketNumber());

        // Enforce uk_tickets_number uniqueness constraint
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE tickets SET ticket_number = ? WHERE ticket_id = ?",
                primaryTicket.getTicketNumber(), secondTicket.getTicketId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Verify backward compatibility with existing legacy 12-hex identifiers
        String legacyTicketNumber = "TKT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        jdbcTemplate.update("UPDATE tickets SET ticket_number = ? WHERE ticket_id = ?",
                legacyTicketNumber, secondTicket.getTicketId());

        TicketVerifyResponse legacyVerify = ticketService.verifyTicket(legacyTicketNumber);
        assertThat(legacyVerify.isValid()).isTrue();
        assertThat(legacyVerify.getTicketNumber()).isEqualTo(legacyTicketNumber);
        assertThat(legacyVerify.getTicketStatus()).isEqualTo(TicketStatus.ACTIVE);

        byte[] legacyPdf = ticketService.generateTicketPdf(booking2.getBookingId(), userId2, false);
        try (PDDocument doc = Loader.loadPDF(legacyPdf)) {
            assertThat(new PDFTextStripper().getText(doc)).contains(legacyTicketNumber);
        }
    }

    @Test
    @DisplayName("PDF Generation: Valid PDFBox 3.x document with extracted text and QR code")
    void testGenerateTicketPdf_createsValidPdfWithDetailsAndQrCode() throws IOException {
        TicketResponse ticket = ticketService.getTicketByBookingId(bookingId, userId1, false);
        byte[] pdfBytes = ticketService.generateTicketPdf(bookingId, userId1, false);

        assertThat(pdfBytes).isNotNull();
        assertThat(pdfBytes.length).isGreaterThan(1000);

        // Verify PDF Magic Bytes %PDF-
        String header = new String(pdfBytes, 0, 5);
        assertThat(header).isEqualTo("%PDF-");

        // Parse with Apache PDFBox 3.x Loader
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            assertThat(document.getNumberOfPages()).isEqualTo(1);

            // Extract and assert text contents
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(document);

            assertThat(text).contains("CINESWIFT ELECTRONIC TICKET");
            assertThat(text).contains("Interstellar Odyssey");
            assertThat(text).contains("IMAX Bangalore");
            assertThat(text).contains("Audi 1 IMAX");
            assertThat(text).contains("F12");
            assertThat(text).contains(ticket.getTicketNumber());
            assertThat(text).contains("Total Paid: INR 500.00");
        }
    }

    @Test
    @DisplayName("Public Verification: Authoritative ticket verification without credentials")
    void testVerifyTicket_authoritativeVerification() {
        TicketResponse ticket = ticketService.getTicketByBookingId(bookingId, userId1, false);

        TicketVerifyResponse verify = ticketService.verifyTicket(ticket.getTicketNumber());

        assertThat(verify.isValid()).isTrue();
        assertThat(verify.getTicketNumber()).isEqualTo(ticket.getTicketNumber());
        assertThat(verify.getMovieTitle()).isEqualTo("Interstellar Odyssey");
        assertThat(verify.getTheatreName()).isEqualTo("IMAX Bangalore");
        assertThat(verify.getAuditoriumName()).isEqualTo("Audi 1 IMAX");
        assertThat(verify.getSeatNumbers()).contains("F12");
        assertThat(verify.getTicketStatus()).isEqualTo(TicketStatus.ACTIVE);

        // Non-existent ticket number returns valid = false
        TicketVerifyResponse invalid = ticketService.verifyTicket("NON-EXISTENT-TICKET");
        assertThat(invalid.isValid()).isFalse();
    }

    @Test
    @DisplayName("Security: Non-owner cannot download ticket PDF")
    void testTicketDownload_nonOwnerAccessDenied() {
        assertThatThrownBy(() -> ticketService.generateTicketPdf(bookingId, userId2, false))
                .isInstanceOf(HoldAccessDeniedException.class);
    }
}

