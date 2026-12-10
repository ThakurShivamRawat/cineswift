package com.cineswift.booking;

import com.cineswift.booking.api.dto.booking.BookingResponse;
import com.cineswift.booking.api.dto.booking.CreateBookingRequest;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.model.BookingSeatStatus;
import com.cineswift.booking.api.model.BookingStatus;
import com.cineswift.booking.api.model.ShowInventoryStatus;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.internal.entity.Booking;
import com.cineswift.booking.internal.entity.BookingSeat;
import com.cineswift.booking.internal.entity.ShowInventory;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.BookingSeatRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ShowLockingConcurrencyIntegrationTest {

    @Autowired
    private ShowService showService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private com.cineswift.booking.internal.repository.ShowInventoryRepository showInventoryRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private com.cineswift.show.api.spi.ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    private com.cineswift.test.util.TestFixtureRegistry registry;

    private Long hostUserId;
    private Long customerUserId;
    private Long theatreId;
    private Long auditoriumId;
    private Long scheduleId;
    private Long movieId;
    private Long releaseId;
    private Long projId;
    private Long showId;
    private Long sectionId;
    private Long seatId1;
    private Long seatId2;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        hostUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1990-01-01', ?, 'hash', 'Host User', '1234567890', 'HOST', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "lock_host_" + suffix + "@test.com");

        customerUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (user_dob, user_email, password_hash, user_full_name, user_phone_number, user_role, user_account_status, created_at, updated_at) " +
                        "VALUES ('1995-01-01', ?, 'hash', 'Cust User', '1234567891', 'CUSTOMER', 'ACTIVE', NOW(), NOW()) RETURNING user_id",
                Long.class, "lock_cust_" + suffix + "@test.com");

        theatreId = jdbcTemplate.queryForObject(
                "INSERT INTO theatres (theatre_name, address_line, city, state, locality, pincode, theatre_latitude, theatre_longitude, owner_user_id, theatre_status, created_at, updated_at) " +
                        "VALUES (?, '100 Feet Rd', 'BLR', 'KA', 'Koramangala', '560034', 12.9, 77.6, ?, 'ACTIVE', NOW(), NOW()) RETURNING theatre_id",
                Long.class, "Theatre " + suffix, hostUserId);

        auditoriumId = jdbcTemplate.queryForObject(
                "INSERT INTO auditoriums (theatre_id, auditorium_name, \"rows\", \"columns\", created_at, updated_at) " +
                        "VALUES (?, ?, 10, 10, NOW(), NOW()) RETURNING auditorium_id",
                Long.class, theatreId, "Aud " + suffix);

        sectionId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) " +
                        "VALUES (?, 'Balcony', NOW(), NOW()) RETURNING section_id",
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

        projId = jdbcTemplate.queryForObject(
                "INSERT INTO projections (projection_name, created_at, updated_at) " +
                        "VALUES (?, NOW(), NOW()) RETURNING projection_id",
                Long.class, "Proj " + suffix);

        movieId = jdbcTemplate.queryForObject(
                "INSERT INTO movies (movie_title, movie_description, created_at, updated_at) " +
                        "VALUES (?, 'Desc', NOW(), NOW()) RETURNING movie_id",
                Long.class, "Movie " + suffix);

        jdbcTemplate.update("INSERT INTO movie_projection (movie_id, projection_id, created_at) VALUES (?, ?, NOW())", movieId, projId);

        releaseId = 1L;
        jdbcTemplate.update(
                "INSERT INTO movie_releases (movie_id, movie_release_id, language_id, certificate_id, movie_duration, release_date, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, 120, '2026-10-01', NOW(), NOW())",
                movieId, releaseId, langId, certId);

        scheduleId = jdbcTemplate.queryForObject(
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
                .price(new BigDecimal("350.00"))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(showId, auditoriumId);

        registry.registerUser(hostUserId);
        registry.registerUser(customerUserId);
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
    void tearDown() {
        try {
            if (showId != null) {
                holdService.invalidateShowHolds(showId);
            }
        } finally {
            if (registry != null) {
                if (showId != null) {
                    registry.registerBookings(jdbcTemplate.queryForList(
                            "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, showId));
                }
                registry.cleanUp();
            }
        }
    }

    @Test
    @DisplayName("Locking: Calling lock methods without active transaction fails with IllegalTransactionStateException (MANDATORY)")
    void testMandatoryTransactionEnforcement() {
        assertThatThrownBy(() -> showService.lockShowForHoldAcquisition(showId))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThatThrownBy(() -> showService.lockShowForBooking(showId))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThatThrownBy(() -> showService.lockShowForConfigurationUpdate(showId))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThatThrownBy(() -> showService.lockShowForCancellation(showId))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @DisplayName("Locking: Multiple concurrent lockShowForHoldAcquisition (FOR SHARE) execute concurrently without blocking")
    void testConcurrentShareLocksDoNotBlock() throws Exception {
        int threads = 3;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch finishLatch = new CountDownLatch(1);

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                transactionTemplate.executeWithoutResult(status -> {
                    showService.lockShowForHoldAcquisition(showId);
                    readyLatch.countDown();
                    try {
                        finishLatch.await(3, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {}
                });
            });
        }

        boolean allAcquired = readyLatch.await(3, TimeUnit.SECONDS);
        finishLatch.countDown();
        executor.shutdown();

        assertThat(allAcquired).isTrue();
    }

    @Test
    @DisplayName("Locking: lockShowForConfigurationUpdate (FOR UPDATE) blocks concurrent lockShowForBooking until commit")
    void testExclusiveLockBlocksShareLockUntilCommit() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch allowCommit = new CountDownLatch(1);
        AtomicBoolean shareLockAcquiredWhileUpdateActive = new AtomicBoolean(false);

        // Thread 1: Acquire exclusive FOR UPDATE lock
        Future<?> tx1 = executor.submit(() -> {
            transactionTemplate.executeWithoutResult(status -> {
                showService.lockShowForConfigurationUpdate(showId);
                lockAcquired.countDown();
                try {
                    allowCommit.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {}
            });
        });

        lockAcquired.await(3, TimeUnit.SECONDS);

        // Thread 2: Try to acquire FOR SHARE lock (must wait for Thread 1 to commit)
        Future<?> tx2 = executor.submit(() -> {
            transactionTemplate.executeWithoutResult(status -> {
                showService.lockShowForBooking(showId);
                if (allowCommit.getCount() > 0) {
                    shareLockAcquiredWhileUpdateActive.set(true);
                }
            });
        });

        Thread.sleep(200);
        assertThat(shareLockAcquiredWhileUpdateActive.get()).isFalse();

        allowCommit.countDown();

        tx1.get(5, TimeUnit.SECONDS);
        tx2.get(5, TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(shareLockAcquiredWhileUpdateActive.get()).isFalse();
    }

    @Test
    @DisplayName("Audit 1: Structural update rejected when active confirmed bookings exist")
    void testStructuralUpdate_rejectedWhenActiveBookingsExist() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);
        booking = bookingService.confirmBooking(booking.getBookingId());
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);

        UpdateShowRequest updateReq = UpdateShowRequest.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projId)
                .showDate(LocalDate.of(2026, 10, 16))
                .showStartTime(LocalTime.of(20, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        assertThatThrownBy(() -> showService.updateShow(showId, updateReq, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("booking records exist");
    }

    @Test
    @DisplayName("Audit 2: Structural update rejected when active temporary holds exist")
    void testStructuralUpdate_rejectedWhenActiveHoldsExist() {
        holdService.acquireHold(showId, customerUserId, List.of(seatId1));

        UpdateShowRequest updateReq = UpdateShowRequest.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projId)
                .showDate(LocalDate.of(2026, 10, 16))
                .showStartTime(LocalTime.of(20, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        assertThatThrownBy(() -> showService.updateShow(showId, updateReq, hostUserId, false))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("active seat holds are in progress");
    }

    @Test
    @DisplayName("Audit 3: Show cancellation succeeds when active bookings exist and cancels those bookings transactionally")
    void testShowCancellation_succeedsWithActiveBookings_andCancelsBookingsTransactionally() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        BookingResponse booking = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);
        booking = bookingService.confirmBooking(booking.getBookingId());
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);

        ShowResponse cancelledShow = showService.cancelShow(showId, hostUserId, false);
        assertThat(cancelledShow.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);

        Booking updatedBooking = bookingRepository.findById(booking.getBookingId()).orElseThrow();
        assertThat(updatedBooking.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(updatedBooking.getTotalAmount()).isEqualByComparingTo(new BigDecimal("350.00"));

        List<BookingSeat> seats = bookingSeatRepository.findByBookingId(booking.getBookingId());
        assertThat(seats).hasSize(1);
        assertThat(seats.getFirst().getSeatStatus()).isEqualTo(BookingSeatStatus.CANCELLED);
        assertThat(seats.getFirst().getPrice()).isEqualByComparingTo(new BigDecimal("350.00"));
    }

    @Test
    @DisplayName("Audit 4: Show cancellation succeeds with active holds and resets show inventory to AVAILABLE")
    void testShowCancellation_succeedsWithActiveHolds_andInvalidatesHoldsPostCommit() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(1L);

        ShowResponse cancelledShow = showService.cancelShow(showId, hostUserId, false);
        assertThat(cancelledShow.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);

        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(0L);
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatId1).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.AVAILABLE);
        assertThat(inv.getHoldId()).isNull();
    }

    @Test
    @DisplayName("Audit 5: A rolled-back cancellation preserves active holds in PostgreSQL")
    void testShowCancellation_rollbackDoesNotDeleteValidRedisHolds() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(1L);

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            showService.cancelShow(showId, hostUserId, false);
            throw new RuntimeException("Simulated transaction rollback");
        })).isInstanceOf(RuntimeException.class).hasMessageContaining("Simulated transaction rollback");

        ShowResponse show = showService.getShowById(showId);
        assertThat(show.getShowStatus()).isEqualTo(ShowStatus.SCHEDULED);

        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(1L);
        ShowInventory inv = showInventoryRepository.findByShowIdAndSeatId(showId, seatId1).orElseThrow();
        assertThat(inv.getStatus()).isEqualTo(ShowInventoryStatus.HELD);
        assertThat(inv.getHoldId()).isEqualTo(hold.getHoldId());
    }

    @Test
    @DisplayName("Audit 6: Booking creation and hold acquisition cannot succeed against a cancelled show")
    void testBookingCreation_cannotSucceedAgainstCancelledShow() {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));

        showService.cancelShow(showId, hostUserId, false);

        assertThatThrownBy(() -> bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not open for booking");

        assertThatThrownBy(() -> holdService.acquireHold(showId, customerUserId, List.of(seatId2)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("not open for booking");
    }

    @Test
    @DisplayName("Audit 7: Real concurrent booking versus cancellation race condition resolves deterministically")
    void testConcurrentBookingVersusCancellation_raceCondition() throws Exception {
        HoldResponse hold = holdService.acquireHold(showId, customerUserId, List.of(seatId1));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        AtomicReference<BookingResponse> bookingOutcome = new AtomicReference<>();
        AtomicReference<Exception> bookingError = new AtomicReference<>();
        AtomicReference<ShowResponse> cancelOutcome = new AtomicReference<>();

        Future<?> f1 = executor.submit(() -> {
            try {
                startLatch.await();
                BookingResponse bkg = bookingService.createBooking(showId, CreateBookingRequest.builder().holdId(hold.getHoldId()).build(), customerUserId);
                bookingOutcome.set(bkg);
            } catch (Exception e) {
                bookingError.set(e);
            }
        });

        Future<?> f2 = executor.submit(() -> {
            try {
                startLatch.await();
                ShowResponse res = showService.cancelShow(showId, hostUserId, false);
                cancelOutcome.set(res);
            } catch (Exception ignored) {}
        });

        startLatch.countDown();
        f1.get(5, TimeUnit.SECONDS);
        f2.get(5, TimeUnit.SECONDS);
        executor.shutdown();

        ShowResponse currentShow = showService.getShowByIdForManagement(showId);
        assertThat(currentShow.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);

        if (bookingOutcome.get() != null) {
            // Booking won race and committed first -> cancellation subsequently cancelled it
            Booking b = bookingRepository.findById(bookingOutcome.get().getBookingId()).orElseThrow();
            assertThat(b.getBookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        } else {
            // Cancellation won race and committed first -> booking was rejected
            assertThat(bookingError.get()).isInstanceOf(ConflictException.class);
        }
    }

    @Test
    @DisplayName("Audit 8: Real concurrent hold acquisition versus cancellation race condition resolves deterministically")
    void testConcurrentHoldAcquisitionVersusCancellation_raceCondition() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        AtomicReference<HoldResponse> holdOutcome = new AtomicReference<>();
        AtomicReference<Exception> holdError = new AtomicReference<>();

        Future<?> f1 = executor.submit(() -> {
            try {
                startLatch.await();
                HoldResponse h = holdService.acquireHold(showId, customerUserId, List.of(seatId1));
                holdOutcome.set(h);
            } catch (Exception e) {
                holdError.set(e);
            }
        });

        Future<?> f2 = executor.submit(() -> {
            try {
                startLatch.await();
                showService.cancelShow(showId, hostUserId, false);
            } catch (Exception ignored) {}
        });

        startLatch.countDown();
        f1.get(5, TimeUnit.SECONDS);
        f2.get(5, TimeUnit.SECONDS);
        executor.shutdown();

        ShowResponse currentShow = showService.getShowByIdForManagement(showId);
        assertThat(currentShow.getShowStatus()).isEqualTo(ShowStatus.CANCELLED);

        // If hold acquired first, post-commit cancellation invalidated it; if cancellation ran first, hold threw ConflictException
        assertThat(holdService.getActiveHoldsCount(showId)).isEqualTo(0L);
    }
}
