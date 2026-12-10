package com.cineswift.payment;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.payment.api.dto.AdminPaymentResponse;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.model.PaymentStatus;
import com.cineswift.payment.api.model.RefundStatus;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.payment.internal.entity.Payment;
import com.cineswift.payment.internal.gateway.MockPaymentGateway;
import com.cineswift.payment.internal.repository.PaymentRepository;
import com.cineswift.payment.internal.service.PaymentRefundRecoveryWorker;
import com.cineswift.payment.internal.service.PaymentRefundWorker;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentRefundRetryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private PaymentRefundWorker paymentRefundWorker;

    @Autowired
    private PaymentRefundRecoveryWorker paymentRefundRecoveryWorker;

    @Autowired
    private MockPaymentGateway mockPaymentGateway;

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

    @AfterEach
    void tearDown() {
        if (mockPaymentGateway != null) {
            mockPaymentGateway.reset();
        }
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
        mockPaymentGateway.reset();
        registry = registryProvider.getObject();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        customerUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Refund User', '1234567811', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "rf_u_" + suffix + "@test.com");

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Refund Host', '1234567812', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "rf_h_" + suffix + "@test.com");

        adminUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1985-01-01', ?, 'hash', 'Refund Admin', '1234567813', 'ADMIN', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "rf_a_" + suffix + "@test.com");

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.93, 77.62, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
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

        registry.registerUser(customerUserId);
        registry.registerUser(hostUserId);
        registry.registerUser(adminUserId);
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
    @DisplayName("1. 3-attempt automatic refund policy: Attempt 1, 2, 3 fail -> transitions to FAILED and excludes from further recovery")
    void automaticRefundRetryPolicy_threeAttemptsExhaustion() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String key = "KEY-REC-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                customerUserId, key);

        // Manually mark payment as REQUIRED refund (simulating stuck / uncompleted refund state)
        Payment payment = paymentRepository.findById(pay.getPaymentId()).orElseThrow();
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setGatewayReference("MOCK-GW-STUCK-" + UUID.randomUUID().toString().substring(0, 8));
        payment.setRefundStatus(RefundStatus.REQUIRED);
        payment.setAutomaticRefundAttempts(0);
        paymentRepository.save(payment);

        // Configure deterministic refund failure in mock gateway
        mockPaymentGateway.setSimulateRefundFailure(true);
        mockPaymentGateway.setSimulatedFailureReason("Bank network timeout");

        // --- Attempt 1 (e.g. immediate attempt) ---
        paymentRefundWorker.claimAndProcessRefund(payment.getPaymentId());

        Payment p1 = paymentRepository.findById(payment.getPaymentId()).orElseThrow();
        assertThat(p1.getAutomaticRefundAttempts()).isEqualTo(1);
        assertThat(p1.getRefundStatus()).isEqualTo(RefundStatus.REQUIRED);
        assertThat(p1.getLastRefundFailureReason()).isEqualTo("Bank network timeout");
        assertThat(p1.getLastRefundAttemptAt()).isNotNull();

        // --- Attempt 2 (first recovery job run) ---
        paymentRefundRecoveryWorker.recoverPendingRefunds();

        Payment p2 = paymentRepository.findById(payment.getPaymentId()).orElseThrow();
        assertThat(p2.getAutomaticRefundAttempts()).isEqualTo(2);
        assertThat(p2.getRefundStatus()).isEqualTo(RefundStatus.REQUIRED);

        // --- Attempt 3 (second recovery job run - final automatic retry) ---
        paymentRefundRecoveryWorker.recoverPendingRefunds();

        Payment p3 = paymentRepository.findById(payment.getPaymentId()).orElseThrow();
        assertThat(p3.getAutomaticRefundAttempts()).isEqualTo(3);
        assertThat(p3.getRefundStatus()).isEqualTo(RefundStatus.FAILED);

        // --- Attempt 4 (third recovery job run) -> MUST NOT process p3 because it's now FAILED! ---
        paymentRefundRecoveryWorker.recoverPendingRefunds();

        Payment p4 = paymentRepository.findById(payment.getPaymentId()).orElseThrow();
        assertThat(p4.getAutomaticRefundAttempts()).isEqualTo(3); // Unchanged!
        assertThat(p4.getRefundStatus()).isEqualTo(RefundStatus.FAILED);
    }

    @Test
    @DisplayName("2. Recovery retry succeeds at attempt 2 -> transitions to COMPLETED")
    void automaticRefundRetryPolicy_succeedsAtAttempt2() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String key = "KEY-REC-2-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                customerUserId, key);

        Payment payment = paymentRepository.findById(pay.getPaymentId()).orElseThrow();
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setGatewayReference("MOCK-GW-REC2-" + UUID.randomUUID().toString().substring(0, 8));
        payment.setRefundStatus(RefundStatus.REQUIRED);
        payment.setAutomaticRefundAttempts(0);
        paymentRepository.save(payment);

        // Attempt 1 fails
        mockPaymentGateway.setSimulateRefundFailure(true);
        paymentRefundWorker.claimAndProcessRefund(payment.getPaymentId());

        Payment p1 = paymentRepository.findById(payment.getPaymentId()).orElseThrow();
        assertThat(p1.getAutomaticRefundAttempts()).isEqualTo(1);
        assertThat(p1.getRefundStatus()).isEqualTo(RefundStatus.REQUIRED);

        // Now gateway recovers!
        mockPaymentGateway.setSimulateRefundFailure(false);

        // Attempt 2 succeeds
        paymentRefundRecoveryWorker.recoverPendingRefunds();

        Payment p2 = paymentRepository.findById(payment.getPaymentId()).orElseThrow();
        assertThat(p2.getAutomaticRefundAttempts()).isEqualTo(2);
        assertThat(p2.getRefundStatus()).isEqualTo(RefundStatus.COMPLETED);
        assertThat(p2.getLastRefundFailureReason()).isNull();
    }

    @Test
    @DisplayName("3. ADMIN manual refund retry: ADMIN can retry FAILED refund; CUSTOMER and HOST are forbidden (403)")
    void adminManualRefundRetry_securityAndWorkflow() throws Exception {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String key = "KEY-ADMIN-" + UUID.randomUUID();
        PaymentResponse pay = paymentService.initiatePayment(
                InitiatePaymentRequest.builder().bookingId(booking.getBookingId()).idempotencyKey(key).build(),
                customerUserId, key);

        // Mark payment as SUCCEEDED, refundStatus = FAILED, automaticRefundAttempts = 3
        Payment payment = paymentRepository.findById(pay.getPaymentId()).orElseThrow();
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setGatewayReference("MOCK-GW-ADMIN-" + UUID.randomUUID().toString().substring(0, 8));
        payment.setRefundStatus(RefundStatus.FAILED);
        payment.setAutomaticRefundAttempts(3);
        payment.setLastRefundFailureReason("Gateway connection refused");
        paymentRepository.save(payment);

        Long paymentId = payment.getPaymentId();

        // 1. Unauthenticated -> 401
        mockMvc.perform(post("/api/admin/payments/{paymentId}/refund/retry", paymentId))
                .andExpect(status().isUnauthorized());

        // 2. CUSTOMER -> 403 Forbidden
        mockMvc.perform(post("/api/admin/payments/{paymentId}/refund/retry", paymentId)
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                                .jwt(j -> j.subject(String.valueOf(customerUserId)).claim("role", "CUSTOMER"))))
                .andExpect(status().isForbidden());

        // 3. HOST -> 403 Forbidden
        mockMvc.perform(post("/api/admin/payments/{paymentId}/refund/retry", paymentId)
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                                .jwt(j -> j.subject(String.valueOf(hostUserId)).claim("role", "HOST"))))
                .andExpect(status().isForbidden());

        // 4. ADMIN -> 200 OK, returns AdminPaymentResponse
        mockPaymentGateway.setSimulateRefundFailure(false);
        mockMvc.perform(post("/api/admin/payments/{paymentId}/refund/retry", paymentId)
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject(String.valueOf(adminUserId)).claim("role", "ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(paymentId))
                .andExpect(jsonPath("$.refundStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.automaticRefundAttempts").value(3))
                .andExpect(jsonPath("$.manualRefundAttempts").value(1))
                .andExpect(jsonPath("$.lastAdminRefundUserId").value(adminUserId));

        Payment updated = paymentRepository.findById(paymentId).orElseThrow();
        assertThat(updated.getRefundStatus()).isEqualTo(RefundStatus.COMPLETED);
        assertThat(updated.getManualRefundAttempts()).isEqualTo(1);
        assertThat(updated.getAutomaticRefundAttempts()).isEqualTo(3);
        assertThat(updated.getLastAdminRefundUserId()).isEqualTo(adminUserId);

        // 5. Subsequent manual retry on already COMPLETED refund -> 409 Conflict
        mockMvc.perform(post("/api/admin/payments/{paymentId}/refund/retry", paymentId)
                        .with(jwt()
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                                .jwt(j -> j.subject(String.valueOf(adminUserId)).claim("role", "ADMIN"))))
                .andExpect(status().isConflict());
    }
}
