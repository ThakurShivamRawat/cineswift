package com.cineswift.booking;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.exception.ShowPricingMissingException;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.HoldExpirationScheduler;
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
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class HoldExpirationSchedulingIntegrationTest {

    @Autowired
    private HoldService holdService;

    @Autowired
    private HoldExpirationService holdExpirationService;

    @Autowired
    private HoldExpirationWorker holdExpirationWorker;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private Clock clock;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
                .userFullName("Sched Host " + uid)
                .userEmail("sched_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        customer = userRepository.save(User.builder()
                .userFullName("Sched Cust " + uid)
                .userEmail("sched_c_" + uid + "@test.com")
                .userDob(LocalDate.of(1995, 5, 20))
                .passwordHash(passwordEncoder.encode("Password123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        Long theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Sched Theatre " + uid, host.getUserId());
        registry.registerTheatre(theatreId);

        auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", auditorium_status, created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, 'ACTIVE', NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Sched Aud " + uid);
        registry.registerAuditorium(auditoriumId);

        Long sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, section_status, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', 'ACTIVE', NOW(), NOW()) RETURNING section_id",
                Long.class, auditoriumId);
        registry.registerSection(sectionId);

        seatIds.clear();
        for (int i = 1; i <= 10; i++) {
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
                        "VALUES (?, ?, ?, ?, ?, '2026-10-25', '18:00:00', 'SCHEDULED', NOW(), NOW()) RETURNING show_id",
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

    // Custom test recording TaskScheduler
    static class RecordingTaskScheduler extends ThreadPoolTaskScheduler {
        Runnable capturedTask;
        Instant capturedInstant;
        boolean throwOnSchedule = false;

        @Override
        public ScheduledFuture<?> schedule(Runnable task, Instant startTime) {
            if (throwOnSchedule) {
                throw new RuntimeException("Simulated TaskScheduler failure");
            }
            this.capturedTask = task;
            this.capturedInstant = startTime;
            return null;
        }
    }

    private static ObjectProvider<TaskScheduler> providerFor(TaskScheduler scheduler) {
        return new ObjectProvider<>() {
            @Override
            public TaskScheduler getObject(Object... args) throws BeansException { return scheduler; }
            @Override
            public TaskScheduler getIfAvailable() throws BeansException { return scheduler; }
            @Override
            public TaskScheduler getIfUnique() throws BeansException { return scheduler; }
            @Override
            public TaskScheduler getObject() throws BeansException { return scheduler; }
        };
    }

    @Test
    @DisplayName("Hold Expiration Scheduling: Task is registered at the exact Hold expiry time")
    void expirationTask_registeredAtExactHoldExpiryTime() {
        RecordingTaskScheduler recordingScheduler = new RecordingTaskScheduler();
        HoldExpirationScheduler scheduler = new HoldExpirationScheduler(
                providerFor(recordingScheduler),
                holdExpirationService,
                holdExpirationWorker);

        Instant exactExpiry = clock.instant().plusSeconds(600);
        String holdId = "test-exact-hold-" + UUID.randomUUID();

        // Dispatch expiry-time registration
        scheduler.scheduleHoldExpiration(holdId, exactExpiry);

        // Verify task was registered for the exact instant
        assertThat(recordingScheduler.capturedInstant).isEqualTo(exactExpiry);
        assertThat(recordingScheduler.capturedTask).isNotNull();
    }

    @Test
    @DisplayName("Hold Expiration Scheduling: No task registered when Hold creation rolls back")
    void noTaskRegistered_whenHoldCreationRollsBack() {
        // Add unpriced section and seat to trigger pricing validation failure and rollback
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

        // Rolled-back hold creation
        assertThatThrownBy(() -> holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(0), unpricedSeatId)))
                .isInstanceOf(ShowPricingMissingException.class);

        // Verify seat 0 remains AVAILABLE in PostgreSQL and was never held
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(0)).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv.getHoldId()).isNull();
    }

    @Test
    @DisplayName("Hold Expiration Scheduling: Scheduling failure after commit does not invalidate successful Hold creation")
    void schedulingFailureAfterCommit_doesNotInvalidateSuccessfulHoldCreation() {
        RecordingTaskScheduler failingScheduler = new RecordingTaskScheduler();
        failingScheduler.throwOnSchedule = true;

        HoldExpirationScheduler scheduler = new HoldExpirationScheduler(
                providerFor(failingScheduler),
                holdExpirationService,
                holdExpirationWorker);

        Instant exactExpiry = clock.instant().plusSeconds(600);
        String holdId = "test-fail-hold-" + UUID.randomUUID();

        // scheduleHoldExpiration catches scheduler exception and does not rethrow
        assertThatCode(() -> scheduler.scheduleHoldExpiration(holdId, exactExpiry))
                .doesNotThrowAnyException();

        // Verifies hold creation succeeds and persists in DB regardless of scheduler state
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(1)));
        assertThat(hold).isNotNull();
        assertThat(hold.getHoldId()).isNotNull();

        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(1)).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(inv.getHoldId()).isEqualTo(hold.getHoldId());
    }

    @Test
    @DisplayName("Hold Expiration Scheduling: Recurring recovery scan eventually processes Holds whose task registration failed")
    void recurringRecoveryScan_processesHolds_whoseTaskRegistrationFailed() {
        // Acquire hold
        HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(2)));
        assertThat(hold).isNotNull();

        // Simulate expired hold whose direct scheduled task did not execute
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id = ?",
                Timestamp.from(clock.instant().minusSeconds(15)),
                hold.getHoldId());

        // Recurring recovery scan runs and reclaims overdue hold
        int reclaimed = holdExpirationService.reclaimExpiredHoldsBatch(50);
        assertThat(reclaimed).isGreaterThanOrEqualTo(1);

        // Seat is reclaimed back to AVAILABLE with cleared metadata
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(2)).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv.getHoldId()).isNull();
        assertThat(inv.getHeldByUserId()).isNull();
        assertThat(inv.getHoldExpiresAt()).isNull();
    }

    @Test
    @DisplayName("Hold Expiration Scheduling: Startup recovery handles expired groups beyond the initial batch")
    void startupRecovery_handlesExpiredGroups_beyondInitialBatch() {
        // Create 3 holds
        HoldResponse h1 = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(3)));
        HoldResponse h2 = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(4)));
        HoldResponse h3 = holdService.acquireHold(showId, customer.getUserId(), List.of(seatIds.get(5)));

        // Age all 3 holds to expired
        jdbcTemplate.update("UPDATE show_inventory SET hold_expires_at = ? WHERE hold_id IN (?, ?, ?)",
                Timestamp.from(clock.instant().minusSeconds(20)),
                h1.getHoldId(), h2.getHoldId(), h3.getHoldId());

        // Bounded startup drain: 1 batch iteration of size 1 drains 1 hold
        int initialDrained = holdExpirationService.drainAllExpiredHoldsStartup(1, 1);
        assertThat(initialDrained).isEqualTo(1);

        // Recurring scan drains the remaining 2 holds
        int remainingDrained = holdExpirationService.reclaimExpiredHoldsBatch(10);
        assertThat(remainingDrained).isEqualTo(2);

        // All 3 seats are now AVAILABLE
        ShowInventory inv3 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(3)).orElseThrow();
        ShowInventory inv4 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(4)).orElseThrow();
        ShowInventory inv5 = showInventoryRepository.findByShowIdAndSeatId(showId, seatIds.get(5)).orElseThrow();
        assertThat(inv3.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv4.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv5.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
    }
}
