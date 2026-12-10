package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.ShowInventoryProvisionerImpl;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class BookingSeatLifecycleIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private User customer1;
    private User customer2;
    private Long showId;
    private Long seatId;
    private Long sectionId;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        User host = userRepository.save(User.builder()
                .userFullName("SeatLife Host " + uid)
                .userEmail("seatlife_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        customer1 = userRepository.save(User.builder()
                .userFullName("SeatLife Cust 1 " + uid)
                .userEmail("seatlife_c1_" + uid + "@test.com")
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer1.getUserId());

        customer2 = userRepository.save(User.builder()
                .userFullName("SeatLife Cust 2 " + uid)
                .userEmail("seatlife_c2_" + uid + "@test.com")
                .userDob(LocalDate.of(1996, 6, 21))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer2.getUserId());

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "SeatLife Theatre " + uid, host.getUserId());
        registry.registerTheatre(theatreId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "SeatLife Aud " + uid);
        registry.registerAuditorium(auditoriumId);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatId = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, 'ACTIVE', NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);
        registry.registerSeat(seatId);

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
                .price(new BigDecimal("250.00"))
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
    @DisplayName("BookingSeat Lifecycle: Cancellation transitions BOOKED to CANCELLED, preserves snapshots without physical deletion, and allows rebooking")
    void bookingCancellation_transitionsBookingSeatToCancelled_preservesSnapshots_andAllowsRebooking() {
        // 1. Initial booking
        HoldResponse hold1 = holdService.acquireHold(showId, customer1.getUserId(), List.of(seatId));
        BookingResponse booking1 = bookingService.createBooking(
                showId,
                CreateBookingRequest.builder().holdId(hold1.getHoldId()).build(),
                customer1.getUserId());
        registry.registerBooking(booking1.getBookingId());

        // Verify initial BookingSeat status BOOKED
        List<BookingSeat> seats1 = bookingSeatRepository.findByBookingId(booking1.getBookingId());
        assertThat(seats1).hasSize(1);
        BookingSeat seatRow1 = seats1.getFirst();
        assertThat(seatRow1.getSeatStatus()).isEqualTo(BookingSeatStatus.BOOKED);
        assertThat(seatRow1.getPrice()).isEqualByComparingTo("250.00");
        assertThat(seatRow1.getSeatId()).isEqualTo(seatId);
        assertThat(seatRow1.getSectionId()).isEqualTo(sectionId);
        Long originalBookingSeatId = seatRow1.getBookingSeatId();

        // Inventory is BOOKED
        ShowInventory invBefore = showInventoryRepository.findByShowIdAndSeatId(showId, seatId).orElseThrow();
        assertThat(invBefore.getStatus()).isEqualTo(ShowInventoryStatus.BOOKED);

        // 2. Cancel Booking
        BookingResponse cancelled = bookingService.cancelBooking(
                booking1.getBookingId(),
                CancelBookingRequest.builder().cancellationReason("Customer change of plan").build(),
                customer1.getUserId(),
                false);
        assertThat(cancelled.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

        // Verify BookingSeat record is NOT physically deleted, and transitions BOOKED -> CANCELLED
        BookingSeat seatRowAfterCancel = bookingSeatRepository.findById(originalBookingSeatId).orElseThrow();
        assertThat(seatRowAfterCancel.getSeatStatus()).isEqualTo(BookingSeatStatus.CANCELLED);
        // Verify snapshot fields remain unchanged
        assertThat(seatRowAfterCancel.getPrice()).isEqualByComparingTo("250.00");
        assertThat(seatRowAfterCancel.getSeatId()).isEqualTo(seatId);
        assertThat(seatRowAfterCancel.getSectionId()).isEqualTo(sectionId);
        assertThat(seatRowAfterCancel.getBookingId()).isEqualTo(booking1.getBookingId());

        // Inventory is released back to AVAILABLE
        ShowInventory invAfter = showInventoryRepository.findByShowIdAndSeatId(showId, seatId).orElseThrow();
        assertThat(invAfter.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(invAfter.getHoldId()).isNull();

        // 3. Rebook the same Show and Seat with Customer 2
        HoldResponse hold2 = holdService.acquireHold(showId, customer2.getUserId(), List.of(seatId));
        BookingResponse booking2 = bookingService.createBooking(
                showId,
                CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(),
                customer2.getUserId());
        registry.registerBooking(booking2.getBookingId());

        // Verify new booking succeeds and has its own BOOKED BookingSeat
        List<BookingSeat> seats2 = bookingSeatRepository.findByBookingId(booking2.getBookingId());
        assertThat(seats2).hasSize(1);
        BookingSeat seatRow2 = seats2.getFirst();
        assertThat(seatRow2.getSeatStatus()).isEqualTo(BookingSeatStatus.BOOKED);
        assertThat(seatRow2.getBookingSeatId()).isNotEqualTo(originalBookingSeatId);

        // Both historical BookingSeat records exist in PostgreSQL: 1 CANCELLED and 1 BOOKED
        List<BookingSeat> allSeatsForShow = bookingSeatRepository.findByShowId(showId);
        assertThat(allSeatsForShow).hasSize(2);
        assertThat(allSeatsForShow).filteredOn(s -> s.getSeatStatus() == BookingSeatStatus.CANCELLED).hasSize(1);
        assertThat(allSeatsForShow).filteredOn(s -> s.getSeatStatus() == BookingSeatStatus.BOOKED).hasSize(1);
    }

    @Test
    @DisplayName("BookingSeat Unique Index: uk_booking_seats_active prevents simultaneous active bookings for same seat")
    void partialUniqueIndex_preventsSimultaneousActiveBookings() {
        HoldResponse hold = holdService.acquireHold(showId, customer1.getUserId(), List.of(seatId));
        BookingResponse booking = bookingService.createBooking(
                showId,
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                customer1.getUserId());
        registry.registerBooking(booking.getBookingId());

        // Attempting to directly insert a second BOOKED BookingSeat for the same (show_id, seat_id) violates uk_booking_seats_active
        BookingSeat duplicateActive = BookingSeat.builder()
                .bookingId(booking.getBookingId())
                .showId(showId)
                .seatId(seatId)
                .sectionId(sectionId)
                .price(new BigDecimal("250.00"))
                .seatStatus(BookingSeatStatus.BOOKED)
                .build();

        assertThatThrownBy(() -> bookingSeatRepository.saveAndFlush(duplicateActive))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("BookingSeat Lifecycle: Payment deadline expiration transitions BookingSeat to CANCELLED and allows rebooking")
    void paymentExpiration_transitionsBookingSeatToCancelled_andAllowsRebooking() {
        HoldResponse hold1 = holdService.acquireHold(showId, customer1.getUserId(), List.of(seatId));
        BookingResponse booking1 = bookingService.createBooking(
                showId,
                CreateBookingRequest.builder().holdId(hold1.getHoldId()).build(),
                customer1.getUserId());
        registry.registerBooking(booking1.getBookingId());

        // Cancel expired booking
        BookingResponse expiredCancelled = bookingService.cancelExpiredBooking(booking1.getBookingId());
        assertThat(expiredCancelled.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

        // BookingSeat transitioned to CANCELLED
        List<BookingSeat> seats = bookingSeatRepository.findByBookingId(booking1.getBookingId());
        assertThat(seats.getFirst().getSeatStatus()).isEqualTo(BookingSeatStatus.CANCELLED);

        // Inventory is back to AVAILABLE
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatId).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);

        // Customer 2 can rebook the seat
        HoldResponse hold2 = holdService.acquireHold(showId, customer2.getUserId(), List.of(seatId));
        BookingResponse booking2 = bookingService.createBooking(
                showId,
                CreateBookingRequest.builder().holdId(hold2.getHoldId()).build(),
                customer2.getUserId());
        registry.registerBooking(booking2.getBookingId());

        assertThat(booking2.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        List<BookingSeat> seats2 = bookingSeatRepository.findByBookingId(booking2.getBookingId());
        assertThat(seats2.getFirst().getSeatStatus()).isEqualTo(BookingSeatStatus.BOOKED);
    }
}
