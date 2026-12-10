package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.inventory.SeatInventoryResponse;
import com.cineswift.booking.api.dto.inventory.ShowInventoryResponse;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.SeatAvailabilityStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowInventoryService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@Import(RedisOutageResilienceIntegrationTest.OutageConfig.class)
class RedisOutageResilienceIntegrationTest {

    @TestConfiguration
    static class OutageConfig {
        @Bean
        @Primary
        public StringRedisTemplate stringRedisTemplate() {
            StringRedisTemplate mock = Mockito.mock(StringRedisTemplate.class);
            when(mock.opsForValue()).thenAnswer(inv -> {
                throw new RedisConnectionFailureException("Simulated Redis network outage: Connection refused");
            });
            when(mock.opsForHash()).thenAnswer(inv -> {
                throw new RedisConnectionFailureException("Simulated Redis network outage: Connection refused");
            });
            when(mock.delete(any(String.class))).thenAnswer(inv -> {
                throw new RedisConnectionFailureException("Simulated Redis network outage: Connection refused");
            });
            when(mock.delete(any(Collection.class))).thenAnswer(inv -> {
                throw new RedisConnectionFailureException("Simulated Redis network outage: Connection refused");
            });
            return mock;
        }
    }

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private ShowInventoryService showInventoryService;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long userId1;
    private Long userId2;
    private Long showId;
    private Long sectionId;
    private Long seatId1;
    private Long seatId2;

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
                        "VALUES ('1995-01-01', ?, 'hash', 'Resilience User 1', '1234567890', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "res_u1_" + suffix + "@test.com");

        userId2 = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Resilience User 2', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "res_u2_" + suffix + "@test.com");

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, userId1);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Executive', NOW(), NOW()) RETURNING section_id",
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("300.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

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
    }

    @Test
    @DisplayName("Redis Outage Resilience: Complete Hold -> Inventory Query -> Booking -> Release cycle succeeds with Redis down")
    void testFullBookingLifecycleSucceedsDuringRedisOutage() {
        // 1. Hold acquisition succeeds in PostgreSQL even though Redis mirroring throws RedisConnectionFailureException
        HoldResponse hold = holdService.acquireHold(showId, userId1, List.of(seatId1));
        assertThat(hold).isNotNull();
        assertThat(hold.getHoldId()).isNotNull();

        ShowInventory heldRow = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1)).getFirst();
        assertThat(heldRow.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(heldRow.getHeldByUserId()).isEqualTo(userId1);

        // 2. Show inventory query falls back to PostgreSQL and accurately reflects HELD status
        ShowInventoryResponse inventory = showInventoryService.getShowInventory(showId);
        SeatInventoryResponse seat1 = inventory.getSections().getFirst().getSeats().stream()
                .filter(s -> s.getSeatId().equals(seatId1)).findFirst().orElseThrow();
        SeatInventoryResponse seat2 = inventory.getSections().getFirst().getSeats().stream()
                .filter(s -> s.getSeatId().equals(seatId2)).findFirst().orElseThrow();
        assertThat(seat1.getStatus()).isEqualTo(SeatAvailabilityStatus.HELD);
        assertThat(seat2.getStatus()).isEqualTo(SeatAvailabilityStatus.AVAILABLE);

        // 3. Booking creation completes and persists booking even though Redis post-commit eviction fails
        CreateBookingRequest bookingRequest = CreateBookingRequest.builder()
                .holdId(hold.getHoldId())
                .build();
        BookingResponse booking = bookingService.createBooking(showId, bookingRequest, userId1);
        assertThat(booking).isNotNull();
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);

        ShowInventory bookedRow = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId1)).getFirst();
        assertThat(bookedRow.getStatus()).isEqualTo(ShowInventoryStatus.BOOKED);

        // 4. Second customer acquires seat 2, then releases hold with Redis down
        HoldResponse hold2 = holdService.acquireHold(showId, userId2, List.of(seatId2));
        assertThat(hold2).isNotNull();

        holdService.releaseHold(showId, hold2.getHoldId(), userId2);

        ShowInventory releasedRow = showInventoryRepository.findByShowIdAndSeatIdIn(showId, List.of(seatId2)).getFirst();
        assertThat(releasedRow.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(releasedRow.getHoldId()).isNull();
    }
}

