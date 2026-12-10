package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class BookingCancellationCutoffIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private Clock clock;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private User customer;
    private User admin;
    private Long showId;
    private final List<Long> seatIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        User host = userRepository.save(User.builder()
                .userFullName("Cutoff Host " + uid)
                .userEmail("cutoff_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        customer = userRepository.save(User.builder()
                .userFullName("Cutoff Cust " + uid)
                .userEmail("cutoff_c_" + uid + "@test.com")
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        admin = userRepository.save(User.builder()
                .userFullName("Cutoff Admin " + uid)
                .userEmail("cutoff_a_" + uid + "@test.com")
                .userDob(LocalDate.of(1985, 3, 10))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(admin.getUserId());

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Cutoff Theatre " + uid, host.getUserId());
        registry.registerTheatre(theatreId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Cutoff Aud " + uid);
        registry.registerAuditorium(auditoriumId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatIds.clear();
        for (int i = 1; i <= 20; i++) {
            Long sId = jdbcTemplate.queryForObject(
                    "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                            "VALUES (?, 'A', ?, 1, ?, 'ACTIVE', NOW(), NOW()) RETURNING seat_id",
                    Long.class, sectionId, i, i);
            registry.registerSeat(sId);
            seatIds.add(sId);
        }

        Long certId = jdbcTemplate.queryForObject(
                "INSERT INTO certificates (certificate_symbol, certificate_description) " +
                        "VALUES (?, 'Universal') RETURNING certificate_id",
                Long.class, "U " + uid);
        registry.registerCertificate(certId);

        Long langId = jdbcTemplate.queryForObject(
                "INSERT INTO languages (language_name) " +
                        "VALUES (?) RETURNING language_id",
                Long.class, "Lang " + uid);
        registry.registerLanguage(langId);

        Long projId = jdbcTemplate.queryForObject(
                "INSERT INTO projections (projection_name, created_at, updated_at) " +
                        "VALUES (?, NOW(), NOW()) RETURNING projection_id",
                Long.class, "Proj " + uid);
        registry.registerProjection(projId);

        Long movieId = jdbcTemplate.queryForObject(
                "INSERT INTO movies (movie_title, movie_description, created_at, updated_at) " +
                        "VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + uid);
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

        ShowSectionPrice price = showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("180.00"))
                .build());
        registry.registerShowSectionPrice(price.getPriceId());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);
        registry.registerShowInventory(showId);
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Cutoff: Customer cancellation before show start succeeds with valid nonblank reason")
    void cancelBooking_beforeShowStart_succeeds() {
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(0)));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());

        BookingResponse cancelled = bookingService.cancelBooking(
                booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Change of plans").build(),
                customer.getUserId(),
                false);

        assertThat(cancelled.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.getCancellationReason()).isEqualTo("Change of plans");
    }

    @Test
    @DisplayName("Cutoff: Customer cancellation after show start is rejected with ConflictException (HTTP 409)")
    void cancelBooking_afterShowStart_rejectedForCustomer() {
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(1)));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());

        // Update show to yesterday relative to application Clock so showStartDateTime is in the past
        LocalDate pastShowDate = LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Kolkata")).minusDays(1);
        jdbcTemplate.update("UPDATE shows SET show_date = ? WHERE show_id = ?", pastShowDate, showId);

        assertThatThrownBy(() -> bookingService.cancelBooking(
                booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Too late").build(),
                customer.getUserId(),
                false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Customer cancellation is not permitted once the show has started");
    }

    @Test
    @DisplayName("Cutoff: Customer cancellation of COMPLETED show is rejected with ConflictException (HTTP 409)")
    void cancelBooking_completedShow_rejectedForCustomer() {
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(2)));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());

        // Update show to COMPLETED
        jdbcTemplate.update("UPDATE shows SET show_status = 'COMPLETED' WHERE show_id = ?", showId);

        assertThatThrownBy(() -> bookingService.cancelBooking(
                booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Show is done").build(),
                customer.getUserId(),
                false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Cannot cancel booking for a completed show");
    }

    @Test
    @DisplayName("Cutoff: ADMIN operational override after show start succeeds with nonblank reason")
    void cancelBooking_afterShowStart_adminOverrideSucceeds() {
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(3)));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(booking.getBookingId());

        // Update show to past relative to application Clock
        LocalDate pastShowDate = LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Kolkata")).minusDays(1);
        jdbcTemplate.update("UPDATE shows SET show_date = ? WHERE show_id = ?", pastShowDate, showId);

        BookingResponse cancelled = bookingService.cancelBooking(
                booking.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Operational emergency admin cancellation").build(),
                admin.getUserId(),
                true);

        assertThat(cancelled.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.getCancellationReason()).isEqualTo("Operational emergency admin cancellation");
    }

    @Test
    @DisplayName("Boundary: 1-character nonblank reason is accepted for both CUSTOMER and ADMIN")
    void cancelBooking_oneCharReason_acceptedForBothCustomerAndAdmin() {
        // Customer 1-char reason
        HoldResponse holdCust = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(4)));
        BookingResponse bookingCust = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdCust.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingCust.getBookingId());

        BookingResponse cancelledCust = bookingService.cancelBooking(
                bookingCust.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("X").build(),
                customer.getUserId(),
                false);
        assertThat(cancelledCust.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelledCust.getCancellationReason()).isEqualTo("X");

        // Admin 1-char reason
        HoldResponse holdAdmin = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(5)));
        BookingResponse bookingAdmin = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdAdmin.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingAdmin.getBookingId());

        BookingResponse cancelledAdmin = bookingService.cancelBooking(
                bookingAdmin.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("A").build(),
                admin.getUserId(),
                true);
        assertThat(cancelledAdmin.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelledAdmin.getCancellationReason()).isEqualTo("A");
    }

    @Test
    @DisplayName("Boundary: 100-character reason is accepted for both CUSTOMER and ADMIN")
    void cancelBooking_hundredCharReason_acceptedForBothCustomerAndAdmin() {
        String hundredCharReason = "R".repeat(100);

        // Customer 100-char reason
        HoldResponse holdCust = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(6)));
        BookingResponse bookingCust = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdCust.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingCust.getBookingId());

        BookingResponse cancelledCust = bookingService.cancelBooking(
                bookingCust.getBookingId(),
                CancelBookingRequest.builder().cancellationReason(hundredCharReason).build(),
                customer.getUserId(),
                false);
        assertThat(cancelledCust.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelledCust.getCancellationReason()).isEqualTo(hundredCharReason);

        // Admin 100-char reason
        HoldResponse holdAdmin = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(7)));
        BookingResponse bookingAdmin = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdAdmin.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingAdmin.getBookingId());

        BookingResponse cancelledAdmin = bookingService.cancelBooking(
                bookingAdmin.getBookingId(),
                CancelBookingRequest.builder().cancellationReason(hundredCharReason).build(),
                admin.getUserId(),
                true);
        assertThat(cancelledAdmin.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelledAdmin.getCancellationReason()).isEqualTo(hundredCharReason);
    }

    @Test
    @DisplayName("Boundary: 101-character reason is rejected with IllegalArgumentException for both CUSTOMER and ADMIN")
    void cancelBooking_hundredAndOneCharReason_rejectedForBothCustomerAndAdmin() {
        String hundredAndOneCharReason = "R".repeat(101);

        // Customer 101-char reason
        HoldResponse holdCust = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(8)));
        BookingResponse bookingCust = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdCust.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingCust.getBookingId());

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingCust.getBookingId(),
                CancelBookingRequest.builder().cancellationReason(hundredAndOneCharReason).build(),
                customer.getUserId(),
                false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not exceed 100 characters");

        // Admin 101-char reason
        HoldResponse holdAdmin = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(9)));
        BookingResponse bookingAdmin = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdAdmin.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingAdmin.getBookingId());

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingAdmin.getBookingId(),
                CancelBookingRequest.builder().cancellationReason(hundredAndOneCharReason).build(),
                admin.getUserId(),
                true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not exceed 100 characters");
    }

    @Test
    @DisplayName("Boundary: Blank reason is rejected with IllegalArgumentException for both CUSTOMER and ADMIN")
    void cancelBooking_blankReason_rejectedForBothCustomerAndAdmin() {
        // Customer blank reason
        HoldResponse holdCust = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(10)));
        BookingResponse bookingCust = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdCust.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingCust.getBookingId());

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingCust.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("   ").build(),
                customer.getUserId(),
                false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not be blank");

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingCust.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("").build(),
                customer.getUserId(),
                false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not be blank");

        // Admin blank reason
        HoldResponse holdAdmin = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(11)));
        BookingResponse bookingAdmin = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdAdmin.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingAdmin.getBookingId());

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingAdmin.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("   ").build(),
                admin.getUserId(),
                true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not be blank");

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingAdmin.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("").build(),
                admin.getUserId(),
                true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not be blank");
    }

    @Test
    @DisplayName("Boundary: Missing reason is rejected with IllegalArgumentException for both CUSTOMER and ADMIN")
    void cancelBooking_missingReason_rejectedForBothCustomerAndAdmin() {
        // Customer missing reason (null request / null field)
        HoldResponse holdCust = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(12)));
        BookingResponse bookingCust = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdCust.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingCust.getBookingId());

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingCust.getBookingId(),
                null,
                customer.getUserId(),
                false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not be blank");

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingCust.getBookingId(),
                CancelBookingRequest.builder().cancellationReason(null).build(),
                customer.getUserId(),
                false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not be blank");

        // Admin missing reason (null request / null field)
        HoldResponse holdAdmin = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(13)));
        BookingResponse bookingAdmin = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(holdAdmin.getHoldId()).build(), customer.getUserId());
        registry.registerBooking(bookingAdmin.getBookingId());

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingAdmin.getBookingId(),
                null,
                admin.getUserId(),
                true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not be blank");

        assertThatThrownBy(() -> bookingService.cancelBooking(
                bookingAdmin.getBookingId(),
                CancelBookingRequest.builder().cancellationReason(null).build(),
                admin.getUserId(),
                true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cancellation reason must not be blank");
    }
}
