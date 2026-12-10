package com.cineswift.payment;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentInitiationSecurityAndIdempotencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private Long customerUserId;
    private Long hostUserId;
    private Long adminUserId;
    private Long showId;
    private Long seatId1;
    private Long seatId2;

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

        customerUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Cust User', '1234567801', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "cust_" + suffix + "@test.com");

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Host User', '1234567802', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "host_" + suffix + "@test.com");

        adminUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1985-01-01', ?, 'hash', 'Admin User', '1234567803', 'ADMIN', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "admin_" + suffix + "@test.com");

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
                .price(new BigDecimal("250.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(customerUserId);
        registry.registerUser(hostUserId);
        registry.registerUser(adminUserId);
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
    @DisplayName("1. CUSTOMER can initiate payment; HOST and ADMIN are forbidden (403); unauthenticated is 401")
    void paymentInitiation_roleRestrictions() throws Exception {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String key = "KEY-" + UUID.randomUUID();
        String payload = String.format("{\"bookingId\":%d, \"idempotencyKey\":\"%s\"}", booking.getBookingId(), key);

        // 1. Unauthenticated -> 401
        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());

        // 2. HOST -> 403 Forbidden
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                                .jwt(j -> j.subject(String.valueOf(hostUserId)).claim("role", "HOST")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // 3. ADMIN -> 403 Forbidden (ADMIN cannot initiate customer payments)
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject(String.valueOf(adminUserId)).claim("role", "ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // 4. CUSTOMER owner -> 201 Created
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingId").value(booking.getBookingId()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.currency").value("INR"));
    }

    @Test
    @DisplayName("2. Idempotency key length: 64 characters accepted, 65 characters rejected with 400")
    void paymentInitiation_idempotencyKeyLengthEnforced() throws Exception {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String valid64Key = "A".repeat(64);
        String invalid65Key = "B".repeat(65);

        // 65 chars in body -> 400
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"bookingId\":%d, \"idempotencyKey\":\"%s\"}", booking.getBookingId(), invalid65Key)))
                .andExpect(status().isBadRequest());

        // 65 chars in header -> 400
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER")))
                        .header("Idempotency-Key", invalid65Key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"bookingId\":%d}", booking.getBookingId())))
                .andExpect(status().isBadRequest());

        // 64 chars accepted -> 201
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"bookingId\":%d, \"idempotencyKey\":\"%s\"}", booking.getBookingId(), valid64Key)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idempotencyKey").value(valid64Key));
    }

    @Test
    @DisplayName("3. Dual-source idempotency keys: matching header and body accepted, conflicting values rejected with 400")
    void paymentInitiation_dualSourceIdempotencyKeyMatching() throws Exception {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String key1 = "KEY-MATCH-" + UUID.randomUUID();
        String key2 = "KEY-CONFLICT-" + UUID.randomUUID();

        // Mismatched header and body -> 400
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER")))
                        .header("Idempotency-Key", key1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"bookingId\":%d, \"idempotencyKey\":\"%s\"}", booking.getBookingId(), key2)))
                .andExpect(status().isBadRequest());

        // Matching header and body (with whitespace) -> 201
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER")))
                        .header("Idempotency-Key", "  " + key1 + "  ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"bookingId\":%d, \"idempotencyKey\":\"%s\"}", booking.getBookingId(), key1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idempotencyKey").value(key1));
    }

    @Test
    @DisplayName("4. Same user + same key + same booking returns original payment; different booking returns 409")
    void paymentInitiation_scopedIdempotencyBehavior() throws Exception {
        HoldResponse hold1 = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking1 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold1.getHoldId()).build(), customerUserId);

        HoldResponse hold2 = holdService.acquireHold(showId, customerUserId, List.of(seatId2));
        BookingResponse booking2 = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(), customerUserId);

        String key = "KEY-IDEMP-" + UUID.randomUUID();

        // First attempt on booking1 -> 201
        PaymentResponse pay1 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking1.getBookingId()).idempotencyKey(key).build(),
                customerUserId, key);

        // Same user + same key + same booking -> returns pay1 (idempotent)
        PaymentResponse pay1Repeat = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking1.getBookingId()).idempotencyKey(key).build(),
                customerUserId, key);
        assertThat(pay1Repeat.getPaymentId()).isEqualTo(pay1.getPaymentId());

        // Same user + same key + different booking -> returns 409 Conflict
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"bookingId\":%d, \"idempotencyKey\":\"%s\"}", booking2.getBookingId(), key)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("5. Active attempt prevents another active attempt (409 Conflict); subsequent attempt allowed after failure with new key")
    void paymentInitiation_activeAttemptIsolationAndRetryAfterFailure() throws Exception {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String key1 = "KEY-ATTEMPT1-" + UUID.randomUUID();
        String key2 = "KEY-ATTEMPT2-" + UUID.randomUUID();

        // 1. Initial attempt -> creates PENDING payment
        PaymentResponse pay1 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key1).build(),
                customerUserId, key1);
        assertThat(pay1.getStatus()).isEqualTo(PaymentStatus.PENDING);

        // 2. Second active attempt with new key while attempt 1 is PENDING -> 409 Conflict
        mockMvc.perform(post("/api/payments")
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"bookingId\":%d, \"idempotencyKey\":\"%s\"}", booking.getBookingId(), key2)))
                .andExpect(status().isConflict());

        // 3. Mark attempt 1 as FAILED
        paymentService.simulatePaymentOutcome(pay1.getPaymentId(),
                SimulatePaymentRequest.builder().outcome(PaymentOutcome.FAILURE).reason("Card declined").build(),
                customerUserId);

        // 4. Reusing old key1 after failure must return the existing FAILED payment (not create a new attempt)
        PaymentResponse reused = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key1).build(),
                customerUserId, key1);
        assertThat(reused.getPaymentId()).isEqualTo(pay1.getPaymentId());
        assertThat(reused.getStatus()).isEqualTo(PaymentStatus.FAILED);

        // 5. Supplying a new key2 creates a brand new payment attempt!
        PaymentResponse pay2 = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key2).build(),
                customerUserId, key2);
        assertThat(pay2.getPaymentId()).isNotEqualTo(pay1.getPaymentId());
        assertThat(pay2.getStatus()).isEqualTo(PaymentStatus.PENDING);
    }
}
