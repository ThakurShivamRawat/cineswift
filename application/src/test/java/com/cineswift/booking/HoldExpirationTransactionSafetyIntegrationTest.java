package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.ShowPricingMissingException;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.HoldExpirationResult;
import com.cineswift.booking.internal.service.HoldExpirationService;
import com.cineswift.booking.internal.service.HoldExpirationWorker;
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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class HoldExpirationTransactionSafetyIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldExpirationWorker holdExpirationWorker;

    @Autowired
    private HoldExpirationService holdExpirationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private Clock clock;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisionerImpl showInventoryProvisioner;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private User customer;
    private Long showId;
    private Long auditoriumId;
    private final List<Long> seatIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        User host = userRepository.save(User.builder()
                .userFullName("Tx Host " + uid)
                .userEmail("tx_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        customer = userRepository.save(User.builder()
                .userFullName("Tx Cust " + uid)
                .userEmail("tx_c_" + uid + "@test.com")
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Tx Theatre " + uid, host.getUserId());
        registry.registerTheatre(theatreId);

        auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", auditorium_status, created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Tx Aud " + uid);
        registry.registerAuditorium(auditoriumId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', 'ACTIVE', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatIds.clear();
        for (int i = 1; i <= 6; i++) {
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
                .price(new BigDecimal("150.00"))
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
    @DisplayName("Transaction Safety: Rolled-back hold creation does not mutate database or invalidate Redis cache")
    void rolledBackHold_doesNotMutateDatabase_orInvalidateCache() {
        // Add an unpriced active section and seat to trigger pricing validation failure and transaction rollback
        Long unpricedSectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                        "VALUES (?, 'Unpriced Section', 'ACTIVE', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(unpricedSectionId);

        Long unpricedSeatId = jdbcTemplate.queryForObject(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, seat_status, created_at, updated_at) " +
                        "VALUES (?, 'U', 1, 3, 1, 'ACTIVE', NOW(), NOW()) RETURNING seat_id",
                Long.class, unpricedSectionId);
        registry.registerSeat(unpricedSeatId);

        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
        registry.registerRedisKey(cacheKey);
        stringRedisTemplate.opsForValue().set(cacheKey, "PRE_ROLLBACK_GEN");

        // Requesting seats triggers ShowPricingMissingException and rolls back
        assertThatThrownBy(() -> holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(0), unpricedSeatId)))
                .isInstanceOf(ShowPricingMissingException.class);

        // Inventory seat 0 remains AVAILABLE in PostgreSQL (never HELD)
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(0)).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv.getHoldId()).isNull();

        // Redis cache generation was NOT deleted
        String cached = stringRedisTemplate.opsForValue().get(cacheKey);
        assertThat(cached).isEqualTo("PRE_ROLLBACK_GEN");
    }

    @Test
    @DisplayName("Transaction Safety: Post-commit Redis cache invalidation occurs strictly after PostgreSQL commit")
    void committedHold_invalidatesRedisCache_strictlyAfterCommit() {
        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
        String genKey = BookingRedisKeys.inventoryGenerationKey(showId);
        registry.registerRedisKey(cacheKey);
        registry.registerRedisKey(genKey);
        stringRedisTemplate.opsForValue().set(cacheKey, "STALE_CACHE_PAYLOAD");
        stringRedisTemplate.opsForValue().set(genKey, "OLD_GEN_TOKEN");

        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(1)));
        assertThat(hold).isNotNull();

        // Post-commit synchronization deleted the cache key
        String cached = stringRedisTemplate.opsForValue().get(cacheKey);
        assertThat(cached).isNull();

        // Generation key rotated to a fresh UUID
        String currentGen = stringRedisTemplate.opsForValue().get(genKey);
        assertThat(currentGen).isNotNull();
        assertThat(currentGen).isNotEqualTo("OLD_GEN_TOKEN");
    }

    @Test
    @DisplayName("Booking Conversion Race: Hold expiration cannot release inventory after booking conversion")
    void bookingConversionRace_expirationWorkerCannotReleaseBookedInventory() {
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(2)));
        BookingResponse booking = bookingService.createBooking(
                showId,
                CreateBookingRequest.builder().holdId(hold.getHoldId()).build(),
                customer.getUserId());
        registry.registerBooking(booking.getBookingId());

        // Inventory is BOOKED
        ShowInventory invBefore = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(2)).orElseThrow();
        assertThat(invBefore.getStatus()).isEqualTo(ShowInventoryStatus.BOOKED);

        // Attempt expiration worker execution on that holdId
        HoldExpirationResult result = holdExpirationWorker.reclaimSingleHoldGroup(hold.getHoldId());
        assertThat(result).isEqualTo(HoldExpirationResult.SKIPPED);

        // Inventory remains BOOKED
        ShowInventory invAfter = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(2)).orElseThrow();
        assertThat(invAfter.getStatus()).isEqualTo(ShowInventoryStatus.BOOKED);
    }

    @Test
    @DisplayName("Large Backlog: Holds beyond initial batch limit are drained by subsequent recovery scans")
    void largeBacklog_drainedBySubsequentRecoveryScans() {
        // Create 3 holds
        HoldResponse h1 = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(3)));
        HoldResponse h2 = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(4)));
        HoldResponse h3 = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(5)));

        // Age all 3 holds to expired
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id IN (?, ?, ?)",
                Timestamp.from(clock.instant().minusSeconds(10)),
                h1.getHoldId(), h2.getHoldId(), h3.getHoldId());

        // Simulate a bounded startup drain that only takes 1 batch of 1 iteration
        int drainedInitial = holdExpirationService.drainAllExpiredHoldsStartup(1, 1);
        assertThat(drainedInitial).isEqualTo(1);

        // Subsequent recurring recovery scan drains the remaining 2 holds
        int drainedSubsequent = holdExpirationService.reclaimExpiredHoldsBatch(10);
        assertThat(drainedSubsequent).isEqualTo(2);

        // All seats are now AVAILABLE
        ShowInventory inv3 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(3)).orElseThrow();
        ShowInventory inv4 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(4)).orElseThrow();
        ShowInventory inv5 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(5)).orElseThrow();
        assertThat(inv3.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv4.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv5.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
    }
}
