package com.cineswift.notification;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
import com.cineswift.notification.api.service.NotificationService;
import com.cineswift.notification.internal.service.NotificationServiceImpl;
import com.cineswift.payment.api.dto.InitiatePaymentRequest;
import com.cineswift.payment.api.dto.PaymentResponse;
import com.cineswift.payment.api.dto.SimulatePaymentRequest;
import com.cineswift.payment.api.model.PaymentOutcome;
import com.cineswift.payment.api.service.PaymentService;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class NotificationMatrixIntegrationTest {

    @Autowired
    private NotificationService notificationService;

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
    private ListAppender<ILoggingEvent> listAppender;
    private Logger notificationLogger;

    private Long customerUserId;
    private Long adminUserId;
    private Long hostUserId;
    private Long showId;
    private Long seatId;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        notificationLogger = (Logger) LoggerFactory.getLogger(NotificationServiceImpl.class);
        listAppender = new ListAppender<>();
        listAppender.start();
        notificationLogger.addAppender(listAppender);

        String suffix = UUID.randomUUID().toString().substring(0, 8);

        customerUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Notif Customer', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "notif_c_" + suffix + "@test.com");

        adminUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1985-01-01', ?, 'hash', 'Notif Admin', '1234567891', 'ADMIN', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "notif_a_" + suffix + "@test.com");

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Notif Host', '1234567892', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "notif_h_" + suffix + "@test.com");

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES ('PVR Plaza Delhi', 'Connaught Place', 'Delhi', 'DL', 'CP', '110001', 28.63, 77.22, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, hostUserId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, 'Audi 1 Gold', 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Gold', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) " +
                        "VALUES (?, 'UA') RETURNING certificate_id",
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
                        "VALUES ('Dune Part Two', 'Sci-fi epic', NOW(), NOW()) RETURNING movie_id",
                Long.class);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);

        Long releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 166, '2026-10-01', NOW(), NOW())",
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-25', '19:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("400.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(customerUserId);
        registry.registerUser(adminUserId);
        registry.registerUser(hostUserId);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(auditoriumId);
        registry.registerSection(sectionId);
        registry.registerSeat(seatId);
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

    @AfterEach
    void tearDown() {
        if (notificationLogger != null && listAppender != null) {
            notificationLogger.detachAppender(listAppender);
        }
        if (registry != null) {
            if (showId != null) {
                registry.registerBookings(jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, showId));
            }
            registry.cleanUp();
        }
    }

    private List<String> getLoggedNotificationMessages() {
        return listAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    @Test
    @DisplayName("Direct invocation of all 7 approved notification methods logs structured events")
    void directNotificationService_allSevenApprovedEventsLogged() {
        notificationService.sendBookingConfirmation(101L);
        notificationService.sendPaymentFailureNotification(102L, "BANK_DECLINED");
        notificationService.sendRefundNotification(103L, "400.00");
        notificationService.sendScheduleMaintenanceNotification(104L, 201L, "BKG-MAINT-104");
        notificationService.sendShowCancellationNotification(105L, 301L, "BKG-SHOW-105", "Equipment failure", "SUCCEEDED", "REQUIRED");
        notificationService.sendAdminBookingCancellationNotification(106L, "Admin policy check");
        notificationService.sendBookingPaymentDeadlineExpiredNotification(107L);

        List<String> messages = getLoggedNotificationMessages();
        assertThat(messages).hasSize(7);
        assertThat(messages.get(0)).contains("[NOTIFICATION] Booking confirmation notification recorded for booking: 101");
        assertThat(messages.get(1)).contains("[NOTIFICATION] Payment failure notification recorded for booking: 102, reason: BANK_DECLINED");
        assertThat(messages.get(2)).contains("[NOTIFICATION] Refund notification recorded for payment: 103, amount: 400.00");
        assertThat(messages.get(3)).contains("[NOTIFICATION] Schedule maintenance notification event recorded for booking: 104, bookingRef: BKG-MAINT-104, schedule: 201");
        assertThat(messages.get(4)).contains("[NOTIFICATION] Show cancellation notification event recorded for booking: 105, bookingRef: BKG-SHOW-105, show: 301, paymentStatus: SUCCEEDED, refundStatus: REQUIRED, reason: Equipment failure");
        assertThat(messages.get(5)).contains("[NOTIFICATION] Admin booking cancellation recorded for booking: 106, reason: Admin policy check");
        assertThat(messages.get(6)).contains("[NOTIFICATION] Booking payment deadline expired notification recorded for booking: 107");
    }

    @Test
    @DisplayName("Payment success logs booking confirmation notification after commit")
    void paymentSuccess_logsBookingConfirmation() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        listAppender.list.clear();
        String ikey = UUID.randomUUID().toString();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(ikey)
                .build(), customerUserId, ikey);

        // Payment initiation (PENDING) must NOT emit notification
        assertThat(getLoggedNotificationMessages()).isEmpty();

        paymentService.simulatePaymentOutcome(payment.getPaymentId(), SimulatePaymentRequest.builder()
                .outcome(PaymentOutcome.SUCCESS)
                .build(), customerUserId, false);

        List<String> messages = getLoggedNotificationMessages();
        assertThat(messages).anyMatch(m -> m.contains("[NOTIFICATION] Booking confirmation notification recorded for booking: " + booking.getBookingId()));
    }

    @Test
    @DisplayName("Payment failure logs payment failure notification after commit")
    void paymentFailure_logsPaymentFailureNotification() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String ikey = UUID.randomUUID().toString();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(ikey)
                .build(), customerUserId, ikey);

        listAppender.list.clear();
        paymentService.simulatePaymentOutcome(payment.getPaymentId(), SimulatePaymentRequest.builder()
                .outcome(PaymentOutcome.FAILURE)
                .reason("CARD_EXPIRED")
                .build(), customerUserId, false);

        List<String> messages = getLoggedNotificationMessages();
        assertThat(messages).anyMatch(m -> m.contains("[NOTIFICATION] Payment failure notification recorded for booking: " + booking.getBookingId())
                && m.contains("reason: CARD_EXPIRED"));
    }

    @Test
    @DisplayName("Admin booking cancellation logs admin cancellation notification after commit")
    void adminBookingCancellation_logsNotification() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String ikey = UUID.randomUUID().toString();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(ikey)
                .build(), customerUserId, ikey);

        paymentService.simulatePaymentOutcome(payment.getPaymentId(), SimulatePaymentRequest.builder()
                .outcome(PaymentOutcome.SUCCESS)
                .build(), customerUserId, false);

        listAppender.list.clear();
        bookingService.cancelBooking(booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Fraudulent activity detected").build(),
                adminUserId, true);

        List<String> messages = getLoggedNotificationMessages();
        assertThat(messages).anyMatch(m -> m.contains("[NOTIFICATION] Admin booking cancellation recorded for booking: " + booking.getBookingId())
                && m.contains("reason: Fraudulent activity detected"));
    }

    @Test
    @DisplayName("Customer booking cancellation suppresses notification")
    void customerBookingCancellation_suppressesNotification() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        listAppender.list.clear();
        bookingService.cancelBooking(booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Changed my mind").build(),
                customerUserId, false);

        List<String> messages = getLoggedNotificationMessages();
        // Customer cancellations must NOT trigger admin cancellation or any other notification
        assertThat(messages).noneMatch(m -> m.contains("Admin booking cancellation"));
    }

    @Test
    @DisplayName("Booking payment deadline expiration logs deadline expired notification")
    void bookingPaymentDeadlineExpiration_logsNotification() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        listAppender.list.clear();
        bookingService.cancelExpiredBooking(booking.getBookingId());

        List<String> messages = getLoggedNotificationMessages();
        assertThat(messages).anyMatch(m -> m.contains("[NOTIFICATION] Booking payment deadline expired notification recorded for booking: " + booking.getBookingId()));
    }

    @Test
    @DisplayName("Late payment success triggering refund logs refund notification after commit")
    void latePaymentRefund_logsRefundNotification() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);

        String ikey = UUID.randomUUID().toString();
        PaymentResponse payment = paymentService.initiatePayment(InitiatePaymentRequest.builder()
                .bookingId(booking.getBookingId())
                .idempotencyKey(ikey)
                .build(), customerUserId, ikey);

        // Cancel expired booking
        bookingService.cancelExpiredBooking(booking.getBookingId());

        listAppender.list.clear();
        // Now late payment succeeds -> triggers consolidated refund
        paymentService.simulatePaymentOutcome(payment.getPaymentId(), SimulatePaymentRequest.builder()
                .outcome(PaymentOutcome.SUCCESS)
                .build(), customerUserId, false);

        List<String> messages = getLoggedNotificationMessages();
        assertThat(messages).anyMatch(m -> m.contains("[NOTIFICATION] Refund notification recorded for payment: " + payment.getPaymentId())
                && m.contains("amount: 400.00"));
    }
}
