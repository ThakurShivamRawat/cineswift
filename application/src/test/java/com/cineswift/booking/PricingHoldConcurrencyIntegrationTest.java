package com.cineswift.booking;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.pricing.ReplaceShowPricingRequest;
import com.cineswift.booking.api.dto.pricing.SectionPriceItemRequest;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowPricingService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class PricingHoldConcurrencyIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private ShowPricingService showPricingService;

    @Autowired
    private ShowService showService;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long hostUserId;
    private Long customerUserId;
    private Long showId;
    private Long sectionId;
    private Long seatId1;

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

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Host User', '1234567890', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "pr_host_" + suffix + "@test.com");

        customerUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Customer User', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "pr_cust_" + suffix + "@test.com");

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, hostUserId);

        Long auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'VIP', NOW(), NOW()) RETURNING section_id",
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-15', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
                Long.class, scheduleId, movieId, releaseId, auditoriumId, projId);

        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(showId)
                .sectionId(sectionId)
                .price(new BigDecimal("250.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(hostUserId);
        registry.registerUser(customerUserId);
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
    @DisplayName("Pricing vs Hold: Active unexpired hold rejects pricing replacement with 409 Conflict")
    void testActiveHold_rejectsPricingReplacement() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        assertThat(hold.getHoldId()).isNotNull();

        ReplaceShowPricingRequest request = ReplaceShowPricingRequest.builder()
                .sections(List.of(SectionPriceItemRequest.builder().sectionId(sectionId).price(new BigDecimal("350.00")).build()))
                .build();

        assertThatThrownBy(() -> showPricingService.replaceShowPricing(showId, request, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("active seat holds");

        // Release hold, then pricing replacement succeeds
        holdService.releaseHold(showId, hold.getHoldId(), customerUserId);
        var response = showPricingService.replaceShowPricing(showId, request, hostUserId, false);
        assertThat(response.getFirst().getPrice()).isEqualByComparingTo(new BigDecimal("350.00"));
    }

    @Test
    @DisplayName("Pricing vs Hold Concurrency: FOR UPDATE lock on show during pricing update blocks concurrent hold acquisition")
    void testPricingLock_blocksHoldAcquisitionUntilCommit() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch lockAcquiredLatch = new CountDownLatch(1);
        CountDownLatch releaseLockLatch = new CountDownLatch(1);
        AtomicBoolean holdAcquiredBeforeRelease = new AtomicBoolean(false);

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);

        // Thread 1: Acquire exclusive FOR UPDATE lock on show row
        Future<?> pricingLockFuture = executor.submit(() -> {
            txTemplate.executeWithoutResult(status -> {
                showService.lockShowForPricing(showId);
                lockAcquiredLatch.countDown();
                try {
                    releaseLockLatch.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        });

        assertThat(lockAcquiredLatch.await(5, TimeUnit.SECONDS)).isTrue();

        // Thread 2: Concurrent hold acquisition requires shared FOR SHARE lock on show row,
        // so it must be blocked by the exclusive lock on Thread 1
        Future<HoldResponse> holdFuture = executor.submit(() -> {
            HoldResponse res = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
            if (releaseLockLatch.getCount() > 0) {
                holdAcquiredBeforeRelease.set(true);
            }
            return res;
        });

        // Verify hold is not acquired while Thread 1 holds lock
        Thread.sleep(300);
        assertThat(holdFuture.isDone()).isFalse();
        assertThat(holdAcquiredBeforeRelease.get()).isFalse();

        // Release lock
        releaseLockLatch.countDown();
        pricingLockFuture.get(5, TimeUnit.SECONDS);

        // Now Thread 2 completes successfully
        HoldResponse hold = holdFuture.get(5, TimeUnit.SECONDS);
        assertThat(hold).isNotNull();
        assertThat(hold.getHoldId()).isNotNull();

        executor.shutdown();
    }
}

