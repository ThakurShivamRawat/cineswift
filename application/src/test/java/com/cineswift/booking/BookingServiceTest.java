package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CancelBookingRequest;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.HoldNotFoundException;
import com.cineswift.booking.api.exception.ShowPricingMissingException;
import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class BookingServiceTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private ShowService showService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private com.cineswift.show.api.spi.ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId1;
    private Long userId2;
    private Long theatreId;
    private Long showId;
    private Long sectionId;
    private Long seatId1;
    private Long seatId2;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. Users
        userId1 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'User 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "bkg_u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'User 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "bkg_u2_" + suffix + "@test.com");

        // 2. Theatre & Auditorium
        theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, userId1);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'B', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'B', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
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
                        "VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + suffix);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);

        Long releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 120, '2026-10-01', NOW(), NOW())",
                movieId, releaseId, langId, certId);

        java.time.LocalDate today = java.time.LocalDate.now(clock);
        java.time.LocalDate friday = today.with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.FRIDAY));
        java.time.LocalDate thursday = friday.plusDays(6);
        java.time.LocalDate bookingStartDate = today.minusDays(1);

        Long scheduleId = jdbcTemplate.queryForObject(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 'ACTIVE', NOW(), NOW()) RETURNING schedule_id",
                Long.class, theatreId, java.sql.Date.valueOf(friday), java.sql.Date.valueOf(thursday), java.sql.Date.valueOf(bookingStartDate));

        jdbcTemplate.update(
                "INSERT INTO schedule_movie_release (schedule_id, movie_id, movie_release_id, created_at) VALUES (?, ?, ?, NOW())",
                scheduleId, movieId, releaseId);

        showId = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId, java.sql.Date.valueOf(friday));

        // 4. Section Price
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("400.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry = registryProvider.getObject();
        registry.registerUser(userId1);
        registry.registerUser(userId2);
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

    @AfterEach
    void cleanUp() {
        if (registry != null) {
            if (showId != null) {
                registry.registerBookings(jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, showId));
            }
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Stage 5: createBooking confirms booking and transitions PostgreSQL show_inventory to BOOKED with cleared hold metadata")
    void testCreateBooking_success() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1, seatId2));

        CreateBookingRequest request = CreateBookingRequest.builder()
                .holdId(hold.getHoldId())
                .build();

        BookingResponse booking = bookingService.createBooking(showId, request, userId1);
        registry.registerBooking(booking.getBookingId());

        assertThat(booking.getBookingId()).isNotNull();
        assertThat(booking.getBookingReference()).startsWith("BKG-");
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(booking.getPaymentDeadline()).isNotNull();
        assertThat(booking.getTotalAmount()).isEqualByComparingTo(new BigDecimal("800.00"));
        assertThat(booking.getSeats()).hasSize(2);

        for (var s : booking.getSeats()) {
            assertThat(s.getSeatStatus()).isEqualTo(BookingSeatStatus.BOOKED);
            assertThat(s.getPrice()).isEqualByComparingTo(new BigDecimal("400.00"));
        }

        // Verify PostgreSQL show_inventory transitioned to BOOKED with cleared hold metadata
        for (Long seatId : List.of(seatId1, seatId2)) {
            var inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatId).orElseThrow();
            assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.BOOKED);
            assertThat(inv.getHoldId()).isNull();
            assertThat(inv.getHeldByUserId()).isNull();
            assertThat(inv.getHoldExpiresAt()).isNull();
        }
    }

    @Test
    @DisplayName("Stage 5: createBooking idempotent replay by same user returns existing booking")
    void testCreateBooking_idempotentReplay() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));

        CreateBookingRequest request = CreateBookingRequest.builder()
                .holdId(hold.getHoldId())
                .build();

        BookingResponse b1 = bookingService.createBooking(showId, request, userId1);
        registry.registerBooking(b1.getBookingId());
        BookingResponse b2 = bookingService.createBooking(showId, request, userId1);

        assertThat(b1.getBookingId()).isEqualTo(b2.getBookingId());
        assertThat(b1.getBookingReference()).isEqualTo(b2.getBookingReference());
        assertThat(bookingRepository.findAll().stream().filter(b -> b.getHoldId().equals(hold.getHoldId())).count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Stage 5: createBooking with expired or missing hold throws HoldNotFoundException")
    void testCreateBooking_missingHoldThrowsNotFound() {
        CreateBookingRequest request = CreateBookingRequest.builder()
                .holdId(UUID.randomUUID().toString())
                .build();

        assertThatThrownBy(() -> bookingService.createBooking(showId, request, userId1))
                .isInstanceOf(HoldNotFoundException.class);
    }

    @Test
    @DisplayName("Stage 5: createBooking when section pricing is missing throws ShowPricingMissingException (HTTP 409)")
    void testCreateBooking_missingSectionPricing_throwsShowPricingMissingException() {
        Long unpricedSectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES ((SELECT auditorium_id FROM shows WHERE show_id = ?), 'Unpriced Section', NOW(), NOW()) RETURNING section_id",
                Long.class, showId);
        registry.registerSection(unpricedSectionId);

        Long unpricedSeatId = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'U', 1, 3, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, unpricedSectionId);
        registry.registerSeat(unpricedSeatId);

        jdbcTemplate.update(
                "INSERT INTO show_inventory (show_id, seat_id, status, version, created_at, updated_at) VALUES (?, ?, 'AVAILABLE', 0, NOW(), NOW())",
                showId, unpricedSeatId);

        // 1. Verify that acquireHold on unpriced section throws ShowPricingMissingException
        assertThatThrownBy(() -> holdService.acquireHold(showId, userId1, List.of(unpricedSeatId)))
                .isInstanceOf(ShowPricingMissingException.class)
                .isInstanceOf(ConflictException.class);

        // 2. Add temporary test price to allow hold acquisition
        ShowSectionPrice tempPrice = showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(unpricedSectionId)
                .price(new BigDecimal("350.00"))
                .build());

        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(unpricedSeatId));

        // 3. Delete temporary test price so section pricing is missing at booking creation time
        showSectionPriceRepository.delete(tempPrice);

        CreateBookingRequest request = CreateBookingRequest.builder()
                .holdId(hold.getHoldId())
                .build();

        assertThatThrownBy(() -> bookingService.createBooking(showId, request, userId1))
                .isInstanceOf(ShowPricingMissingException.class)
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Pricing not configured for active section " + unpricedSectionId + " in show " + showId);
    }

    @Test
    @DisplayName("Stage 5: cancelBooking marks booking and seats CANCELLED, freeing seats for rebooking")
    void testCancelBooking_freesSeats() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));

        BookingResponse b = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);
        registry.registerBooking(b.getBookingId());

        CancelBookingRequest cancelReq = CancelBookingRequest.builder().cancellationReason("Change of plans").build();
        BookingResponse cancelled = bookingService.cancelBooking(b.getBookingId(), cancelReq, userId1, false);

        assertThat(cancelled.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.getCancellationReason()).isEqualTo("Change of plans");

        for (var s : cancelled.getSeats()) {
            assertThat(s.getSeatStatus()).isEqualTo(BookingSeatStatus.CANCELLED);
        }

        // Customer 2 can now hold and book seatId1!
        HoldResponse newHold = holdService.acquireHold(showId, userId2, List.of(seatId1));
        BookingResponse newBkg = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(newHold.getHoldId()).build(), userId2);
        registry.registerBooking(newBkg.getBookingId());

        assertThat(newBkg.getBookingId()).isNotNull();
        assertThat(newBkg.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    @DisplayName("Stage 5: ShowModificationGuard prevents structural update with confirmed bookings, but allows show cancellation")
    void testShowModificationGuard_blocksStructuralUpdateAndAllowsCancellation() {
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), userId1);
        registry.registerBooking(booking.getBookingId());
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);

        // 1. Structural update is rejected by guard because confirmed bookings exist
        UpdateShowRequest structuralUpdate = UpdateShowRequest.builder()
                .scheduleId(jdbcTemplate.queryForObject("SELECT schedule_id FROM shows WHERE show_id = ?", Long.class, showId))
                .movieId(jdbcTemplate.queryForObject("SELECT movie_id FROM shows WHERE show_id = ?", Long.class, showId))
                .movieReleaseId(1L)
                .auditoriumId(jdbcTemplate.queryForObject("SELECT auditorium_id FROM shows WHERE show_id = ?", Long.class, showId))
                .projectionId(jdbcTemplate.queryForObject("SELECT projection_id FROM shows WHERE show_id = ?", Long.class, showId))
                .showDate(jdbcTemplate.queryForObject("SELECT show_date FROM shows WHERE show_id = ?", java.time.LocalDate.class, showId))
                .showStartTime(java.time.LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        assertThatThrownBy(() -> showService.updateShow(showId, structuralUpdate, userId1, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("booking records exist");

        // 2. Cancellation succeeds with confirmed bookings and cancels them transactionally
        ShowResponse cancelledShow = showService.cancelShow(showId, userId1, false);
        assertThat(cancelledShow.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);

        Booking updatedBooking = bookingRepository.findById(booking.getBookingId()).orElseThrow();
        assertThat(updatedBooking.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);

        List<BookingSeat> seats = bookingSeatRepository.findByBookingId(booking.getBookingId());
        for (BookingSeat s : seats) {
            assertThat(s.getSeatStatus()).isEqualTo(BookingSeatStatus.CANCELLED);
        }
    }
}

