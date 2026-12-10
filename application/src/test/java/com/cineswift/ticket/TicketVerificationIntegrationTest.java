package com.cineswift.ticket;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.ticket.api.dto.TicketResponse;
import com.cineswift.ticket.api.dto.TicketVerifyResponse;
import com.cineswift.ticket.api.model.TicketStatus;
import com.cineswift.ticket.api.service.TicketService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TicketVerificationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private Long userId;
    private Long hostUserId;
    private Long theatreId;
    private Long auditoriumId;
    private Long showId;
    private Long seatId1;
    private Long bookingId;
    private String issuedTicketNumber;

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
        userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Ticket Verif Customer', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "tverif_c_" + suffix + "@test.com");

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Ticket Verif Host', '1234567891', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "tverif_h_" + suffix + "@test.com");

        // 2. Theatre & Auditorium
        theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES ('PVR Nexus Koramangala', 'Hosur Road', 'Bangalore', 'KA', 'Koramangala', '560095', 12.93, 77.61, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, hostUserId);

        auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, 'Audi 1 4DX', 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Executive', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        // 3. Movie, Release, Schedule, Show
        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) " +
                        "VALUES (?, 'UA Description') RETURNING certificate_id",
                Long.class, "UA " + suffix);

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
                        "VALUES ('Oppenheimer IMAX', 'Chronicle of J. Robert Oppenheimer', NOW(), NOW()) RETURNING movie_id",
                Long.class);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);

        Long releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 180, '2026-10-01', NOW(), NOW())",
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-20', '18:30:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        // 4. Section Price & Show Inventory
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("350.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(userId);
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

        // 5. Booking & Payment -> Ticket Issuance
        HoldResponse hold = holdService.acquireHold(showId, userId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId);
        bookingId = booking.getBookingId();

        String ikey = UUID.randomUUID().toString();
        var payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(bookingId)
                .idempotencyKey(ikey)
                .build(), userId, ikey);

        paymentService.simulatePaymentOutcome(payment.getPaymentId(), SimulatePaymentRequest.builder()
                .outcome(PaymentOutcome.SUCCESS)
                .build(), userId, false);

        TicketResponse ticket = ticketService.getTicketByBookingId(bookingId, userId, false);
        issuedTicketNumber = ticket.getTicketNumber();
    }

    @Test
    @DisplayName("Ticket issuance produces 32-character uppercase hex identifier with TKT- prefix")
    void ticketIssuance_produces32HexCharIdentifier() {
        assertThat(issuedTicketNumber).isNotNull();
        // Prefix is TKT- (4 chars) followed by 32 hex chars: total length 36
        assertThat(issuedTicketNumber).hasSize(36);
        assertThat(issuedTicketNumber).startsWith("TKT-");
        String hexPart = issuedTicketNumber.substring(4);
        assertThat(hexPart).matches("^[0-9A-F]{32}$");
    }

    @Test
    @DisplayName("Legacy 12-char ticket identifier is recognized and verified correctly")
    void legacy12CharTicket_isValidAndVerifiable() {
        // Manually update ticket number to legacy 12-char format (e.g. TKT-ABCDEF123456)
        String legacyTicketNumber = "TKT-A1B2C3D4E5F6";
        jdbcTemplate.update("UPDATE tickets SET ticket_number = ? WHERE booking_id = ?", legacyTicketNumber, bookingId);

        TicketVerifyResponse verifyResponse = ticketService.verifyTicket(legacyTicketNumber);
        assertThat(verifyResponse.isValid()).isTrue();
        assertThat(verifyResponse.getTicketNumber()).isEqualTo(legacyTicketNumber);
        assertThat(verifyResponse.getMovieTitle()).isEqualTo("Oppenheimer IMAX");
        assertThat(verifyResponse.getTheatreName()).isEqualTo("PVR Nexus Koramangala");
        assertThat(verifyResponse.getAuditoriumName()).isEqualTo("Audi 1 4DX");
        assertThat(verifyResponse.getSeatNumbers()).contains("A1");
        assertThat(verifyResponse.getTicketStatus()).isEqualTo(TicketStatus.ACTIVE);
    }

    @Test
    @DisplayName("Unauthenticated public verification endpoint returns non-PII show and ticket status")
    void unauthenticatedPublicVerification_returnsNonPiiPayload() throws Exception {
        mockMvc.perform(get("/api/tickets/{ticketNumber}/verify", issuedTicketNumber)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.ticketNumber").value(issuedTicketNumber))
                .andExpect(jsonPath("$.movieTitle").value("Oppenheimer IMAX"))
                .andExpect(jsonPath("$.theatreName").value("PVR Nexus Koramangala"))
                .andExpect(jsonPath("$.auditoriumName").value("Audi 1 4DX"))
                .andExpect(jsonPath("$.seatNumbers[0]").value("A1"))
                .andExpect(jsonPath("$.ticketStatus").value("ACTIVE"))
                // Ensure strictly no customer PII is leaked in public verification
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.userFullName").doesNotExist())
                .andExpect(jsonPath("$.customerName").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.phoneNumber").doesNotExist())
                .andExpect(jsonPath("$.paymentId").doesNotExist())
                .andExpect(jsonPath("$.amount").doesNotExist());
    }

    @Test
    @DisplayName("Show COMPLETED causes ticket verification to report valid=false")
    void showCompleted_ticketVerificationReportsValidFalse() {
        // Transition show to COMPLETED
        jdbcTemplate.update("UPDATE shows SET show_status = 'COMPLETED' WHERE show_id = ?", showId);

        TicketVerifyResponse verifyResponse = ticketService.verifyTicket(issuedTicketNumber);
        assertThat(verifyResponse.isValid()).isFalse();
        // Show status completed does not change active ticketStatus to CANCELLED
        assertThat(verifyResponse.getTicketStatus()).isEqualTo(TicketStatus.ACTIVE);
    }

    @Test
    @DisplayName("Show CANCELLED causes ticket verification to report valid=false and status CANCELLED")
    void showCancelled_ticketVerificationReportsValidFalse() {
        // Transition show to CANCELLED
        jdbcTemplate.update("UPDATE shows SET show_status = 'CANCELLED' WHERE show_id = ?", showId);

        TicketVerifyResponse verifyResponse = ticketService.verifyTicket(issuedTicketNumber);
        assertThat(verifyResponse.isValid()).isFalse();
        assertThat(verifyResponse.getTicketStatus()).isEqualTo(TicketStatus.CANCELLED);
    }

    @Test
    @DisplayName("Theatre INACTIVE while show SCHEDULED retains valid=true")
    void theatreInactive_retainsTicketValidity() {
        // Transition parent theatre to INACTIVE
        jdbcTemplate.update("UPDATE theatres SET theatre_status = 'INACTIVE' WHERE theatre_id = ?", theatreId);

        TicketVerifyResponse verifyResponse = ticketService.verifyTicket(issuedTicketNumber);
        assertThat(verifyResponse.isValid()).isTrue();
        assertThat(verifyResponse.getTicketStatus()).isEqualTo(TicketStatus.ACTIVE);
    }

    @Test
    @DisplayName("Unknown ticket returns valid=false with empty show data")
    void unknownTicket_returnsValidFalse() throws Exception {
        mockMvc.perform(get("/api/tickets/{ticketNumber}/verify", "TKT-NONEXISTENT00000000000000000000")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.ticketNumber").value("TKT-NONEXISTENT00000000000000000000"));
    }
}
