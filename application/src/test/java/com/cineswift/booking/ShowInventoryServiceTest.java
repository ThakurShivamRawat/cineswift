package com.cineswift.booking;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.inventory.SeatInventoryResponse;
import com.cineswift.booking.api.dto.inventory.SectionInventoryResponse;
import com.cineswift.booking.api.dto.inventory.ShowInventoryResponse;
import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.SeatAvailabilityStatus;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowInventoryService;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ShowInventoryServiceTest {

    @Autowired
    private ShowInventoryService showInventoryService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private com.cineswift.show.api.spi.ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId;
    private Long showId;
    private Long sectionId;
    private Long seatId1;
    private Long seatId2;
    private Long seatId3;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. User
        userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Test User', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "inv_user_" + suffix + "@test.com");

        // 2. Theatre, Auditorium, Section, Seats
        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, userId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Premium', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);

        seatId1 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 1, 1, 1, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId2 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 2, 1, 2, NOW(), NOW()) RETURNING seat_id",
                Long.class, sectionId);

        seatId3 = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) " +
                        "VALUES (?, 'A', 3, 1, 3, NOW(), NOW()) RETURNING seat_id",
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

        Long scheduleId = jdbcTemplate.queryForObject(
                "INSERT INTO schedules (theatre_id, from_date, to_date, booking_start_date, schedule_status, created_at, updated_at) " +
                        "VALUES (?, '2026-10-01', '2026-10-31', '2026-09-25', 'ACTIVE', NOW(), NOW()) RETURNING schedule_id",
                Long.class, theatreId);

        jdbcTemplate.update(
                "INSERT INTO schedule_movie_release (schedule_id, movie_id, movie_release_id, created_at) VALUES (?, ?, ?, NOW())",
                scheduleId, movieId, releaseId);

        showId = jdbcTemplate.queryForObject(
                "INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        // 4. Section Price
        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("300.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(userId);
        registry.registerTheatre(theatreId);
        registry.registerAuditorium(auditoriumId);
        registry.registerSection(sectionId);
        registry.registerSeat(seatId1);
        registry.registerSeat(seatId2);
        registry.registerSeat(seatId3);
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
    void cleanUpRedis() {
        if (registry != null) {
            if (showId != null) {
                registry.registerBookings(jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, showId));
            }
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Stage 4: getShowInventory returns AVAILABLE for unheld seats")
    void testGetShowInventory_allAvailable() {
        ShowInventoryResponse inventory = showInventoryService.getShowInventory(showId);

        assertThat(inventory.getShowId()).isEqualTo(showId);
        assertThat(inventory.getSections()).hasSize(1);

        SectionInventoryResponse section = inventory.getSections().getFirst();
        assertThat(section.getSectionId()).isEqualTo(sectionId);
        assertThat(section.getPrice()).isEqualByComparingTo(new BigDecimal("300.00"));
        assertThat(section.getSeats()).hasSize(3);

        for (SeatInventoryResponse seat : section.getSeats()) {
            assertThat(seat.getStatus()).isEqualTo(SeatAvailabilityStatus.AVAILABLE);
        }
    }

    @Test
    @DisplayName("Stage 4: getShowInventory reflects HELD when seat is held in PostgreSQL show_inventory")
    void testGetShowInventory_reflectsHeld() {
        holdService.acquireHold(showId, userId, List.of(seatId1));

        ShowInventoryResponse inventory = showInventoryService.getShowInventory(showId);
        SectionInventoryResponse section = inventory.getSections().getFirst();

        SeatInventoryResponse s1 = section.getSeats().stream().filter(s -> s.getSeatId().equals(seatId1)).findFirst().orElseThrow();
        SeatInventoryResponse s2 = section.getSeats().stream().filter(s -> s.getSeatId().equals(seatId2)).findFirst().orElseThrow();

        assertThat(s1.getStatus()).isEqualTo(SeatAvailabilityStatus.HELD);
        assertThat(s2.getStatus()).isEqualTo(SeatAvailabilityStatus.AVAILABLE);
    }

    @Test
    @DisplayName("Stage 4: getShowInventory reflects BOOKED for persistent bookings")
    void testGetShowInventory_bookedOverridesHeld() {
        // Create confirmed booking in PostgreSQL for seatId1
        Booking booking = bookingRepository.save(Booking.builder()
                .bookingReference("BKG-" + UUID.randomUUID().toString().substring(0, 8))
                .holdId(UUID.randomUUID().toString())
                .userId(userId)
                .showId(showId)
                .bookingStatus(BookingStatus.CONFIRMED)
                .totalAmount(new BigDecimal("300.00"))
                .build());

        Long showInventoryId = jdbcTemplate.queryForObject(
                "SELECT show_inventory_id FROM show_inventory WHERE show_id = ? AND seat_id = ?",
                Long.class, showId, seatId1);

        jdbcTemplate.update("UPDATE show_inventory SET status = 'BOOKED', hold_id = NULL, held_by_user_id = NULL, hold_expires_at = NULL WHERE show_inventory_id = ?", showInventoryId);

        bookingSeatRepository.save(BookingSeat.builder()
                .bookingId(booking.getBookingId())
                .showInventoryId(showInventoryId)
                .showId(showId)
                .seatId(seatId1)
                .sectionId(sectionId)
                .price(new BigDecimal("300.00"))
                .seatStatus(BookingSeatStatus.BOOKED)
                .build());

        ShowInventoryResponse inventory = showInventoryService.getShowInventory(showId);
        SectionInventoryResponse section = inventory.getSections().getFirst();

        SeatInventoryResponse s1 = section.getSeats().stream().filter(s -> s.getSeatId().equals(seatId1)).findFirst().orElseThrow();
        assertThat(s1.getStatus()).isEqualTo(SeatAvailabilityStatus.BOOKED);
    }

    @Test
    @DisplayName("Fix 4: Missing show_inventory row fails closed with ShowInventoryIntegrityException")
    void testMissingInventoryRow_failsClosed() {
        // Delete inventory record for seatId3
        jdbcTemplate.update("DELETE FROM show_inventory WHERE show_id = ? AND seat_id = ?", showId, seatId3);

        // Invalidate cache first to force PostgreSQL load
        stringRedisTemplate.delete(BookingRedisKeys.inventoryCacheKey(showId));

        assertThatThrownBy(() -> showInventoryService.getShowInventory(showId))
                .isInstanceOf(com.cineswift.booking.api.exception.ShowInventoryIntegrityException.class)
                .hasMessageContaining("Show inventory integrity error");
    }

    @Test
    @DisplayName("Fix 7: Redis inventory cache TTL is bounded by earliest active hold expiration")
    void testInventoryCacheTtl_boundedByEarliestHold() {
        stringRedisTemplate.delete(BookingRedisKeys.inventoryCacheKey(showId));

        HoldResponse hold = holdService.acquireHold(showId, userId, List.of(seatId1));
        assertThat(hold.getHoldId()).isNotNull();

        // Read inventory to populate cache
        showInventoryService.getShowInventory(showId);

        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
        Long ttl = stringRedisTemplate.getExpire(cacheKey);
        assertThat(ttl).isNotNull().isGreaterThan(0L).isLessThanOrEqualTo(10L);
    }

    @Test
    @DisplayName("Fix 7b: Subsecond remaining hold TTL (< 1s after 250ms margin) skips Redis cache write")
    void testInventoryCacheTtl_subsecondHoldSkipsCacheWrite() {
        stringRedisTemplate.delete(BookingRedisKeys.inventoryCacheKey(showId));
        stringRedisTemplate.delete(BookingRedisKeys.inventoryGenerationKey(showId));

        HoldResponse hold = holdService.acquireHold(showId, userId, List.of(seatId1));
        assertThat(hold.getHoldId()).isNotNull();

        // Set hold to expire in 500ms from now
        jdbcTemplate.update(
                "UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().plusMillis(500)),
                hold.getHoldId());

        // Invalidate cache again
        stringRedisTemplate.delete(BookingRedisKeys.inventoryCacheKey(showId));

        ShowInventoryResponse inventory = showInventoryService.getShowInventory(showId);
        assertThat(inventory).isNotNull();

        // Safe TTL calculation: (remainingMs - 250ms) / 1000 < 1s => skips cache write
        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
        Boolean cached = stringRedisTemplate.hasKey(cacheKey);
        assertThat(cached).isFalse();
    }

    @Test
    @DisplayName("Generation Token: Cache population initializes and validates generation token")
    void testInventoryCache_initializesAndValidatesGenerationToken() {
        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
        String genKey = BookingRedisKeys.inventoryGenerationKey(showId);
        stringRedisTemplate.delete(cacheKey);
        stringRedisTemplate.delete(genKey);

        ShowInventoryResponse resp = showInventoryService.getShowInventory(showId);
        assertThat(resp).isNotNull();
        assertThat(stringRedisTemplate.hasKey(cacheKey)).isTrue();
        assertThat(stringRedisTemplate.hasKey(genKey)).isTrue();
        String token = stringRedisTemplate.opsForValue().get(genKey);
        assertThat(token).isNotBlank();
    }
}
