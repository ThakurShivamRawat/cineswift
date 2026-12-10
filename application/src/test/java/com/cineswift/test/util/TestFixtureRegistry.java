package com.cineswift.test.util;

import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Isolated prototype test fixture registry for integration tests.
 * Manages explicit registration of persistent test fixtures and executes safe reverse-FK teardown
 * across all 24 persistent PostgreSQL tables and Redis cache keys.
 */
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class TestFixtureRegistry {

    public enum RegistryState {
        OPEN,
        CLEANING,
        COMPLETED,
        FAILED
    }

    public record Snapshot(
            Set<Long> userIds,
            Set<Long> theatreIds,
            Set<Long> auditoriumIds,
            Set<Long> sectionIds,
            Set<Long> seatIds,
            Set<Long> certificateIds,
            Set<Long> genreIds,
            Set<Long> languageIds,
            Set<Long> movieIds,
            Set<Long> projectionIds,
            Set<MovieProjectionId> movieProjectionIds,
            Set<MovieReleaseId> movieReleaseIds,
            Set<Long> scheduleIds,
            Set<ScheduleMovieReleaseId> scheduleMovieReleaseIds,
            Set<Long> showIds,
            Set<Long> showSectionPriceIds,
            Set<Long> showInventoryIds,
            Set<Long> bookingIds,
            Set<Long> bookingSeatIds,
            Set<Long> paymentIds,
            Set<Long> ticketIds,
            Set<String> redisKeys
    ) {
        public boolean isEmpty() {
            return userIds.isEmpty() && theatreIds.isEmpty() && auditoriumIds.isEmpty()
                    && sectionIds.isEmpty() && seatIds.isEmpty() && certificateIds.isEmpty()
                    && genreIds.isEmpty() && languageIds.isEmpty() && movieIds.isEmpty()
                    && projectionIds.isEmpty() && movieProjectionIds.isEmpty() && movieReleaseIds.isEmpty()
                    && scheduleIds.isEmpty() && scheduleMovieReleaseIds.isEmpty() && showIds.isEmpty()
                    && showSectionPriceIds.isEmpty() && showInventoryIds.isEmpty() && bookingIds.isEmpty()
                    && bookingSeatIds.isEmpty() && paymentIds.isEmpty() && ticketIds.isEmpty()
                    && redisKeys.isEmpty();
        }
    }

    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final StringRedisTemplate stringRedisTemplate;

    @Getter
    private RegistryState state = RegistryState.OPEN;

    @Getter
    private int failedStage = -1;

    @Getter
    private String failedEntity = null;

    @Getter
    private Exception failureException = null;

    @Getter
    private Snapshot currentSnapshot = null;

    // Internal collections protected by synchronized(this)
    private final Set<Long> userIds = new LinkedHashSet<>();
    private final Set<Long> theatreIds = new LinkedHashSet<>();
    private final Set<Long> auditoriumIds = new LinkedHashSet<>();
    private final Set<Long> sectionIds = new LinkedHashSet<>();
    private final Set<Long> seatIds = new LinkedHashSet<>();
    private final Set<Long> certificateIds = new LinkedHashSet<>();
    private final Set<Long> genreIds = new LinkedHashSet<>();
    private final Set<Long> languageIds = new LinkedHashSet<>();
    private final Set<Long> movieIds = new LinkedHashSet<>();
    private final Set<Long> projectionIds = new LinkedHashSet<>();
    private final Set<MovieProjectionId> movieProjectionIds = new LinkedHashSet<>();
    private final Set<MovieReleaseId> movieReleaseIds = new LinkedHashSet<>();
    private final Set<Long> scheduleIds = new LinkedHashSet<>();
    private final Set<ScheduleMovieReleaseId> scheduleMovieReleaseIds = new LinkedHashSet<>();
    private final Set<Long> showIds = new LinkedHashSet<>();
    private final Set<Long> showSectionPriceIds = new LinkedHashSet<>();
    private final Set<Long> showInventoryIds = new LinkedHashSet<>();
    private final Set<Long> bookingIds = new LinkedHashSet<>();
    private final Set<Long> bookingSeatIds = new LinkedHashSet<>();
    private final Set<Long> paymentIds = new LinkedHashSet<>();
    private final Set<Long> ticketIds = new LinkedHashSet<>();
    private final Set<String> redisKeys = new LinkedHashSet<>();
    private final Set<String> preExistingRedisKeys = new LinkedHashSet<>();

    @Autowired
    public TestFixtureRegistry(
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate,
            @Autowired(required = false) StringRedisTemplate stringRedisTemplate
    ) {
        this(jdbcTemplate, new NamedParameterJdbcTemplate(jdbcTemplate), transactionTemplate, stringRedisTemplate);
    }

    TestFixtureRegistry(
            JdbcTemplate jdbcTemplate,
            NamedParameterJdbcTemplate namedJdbcTemplate,
            TransactionTemplate transactionTemplate,
            StringRedisTemplate stringRedisTemplate
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.namedJdbcTemplate = namedJdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    // --- Synchronized Registration API ---

    public synchronized void registerUser(Long id) {
        checkOpen();
        if (id != null) userIds.add(id);
    }

    public synchronized void registerUsers(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(userIds::add);
    }

    public synchronized void registerTheatre(Long id) {
        checkOpen();
        if (id != null) theatreIds.add(id);
    }

    public synchronized void registerTheatres(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(theatreIds::add);
    }

    public synchronized void registerAuditorium(Long id) {
        checkOpen();
        if (id != null) auditoriumIds.add(id);
    }

    public synchronized void registerAuditoriums(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(auditoriumIds::add);
    }

    public synchronized void registerSection(Long id) {
        checkOpen();
        if (id != null) sectionIds.add(id);
    }

    public synchronized void registerSections(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(sectionIds::add);
    }

    public synchronized void registerSeat(Long id) {
        checkOpen();
        if (id != null) seatIds.add(id);
    }

    public synchronized void registerSeats(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(seatIds::add);
    }

    public synchronized void registerCertificate(Long id) {
        checkOpen();
        if (id != null) certificateIds.add(id);
    }

    public synchronized void registerCertificates(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(certificateIds::add);
    }

    public synchronized void registerGenre(Long id) {
        checkOpen();
        if (id != null) genreIds.add(id);
    }

    public synchronized void registerGenres(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(genreIds::add);
    }

    public synchronized void registerLanguage(Long id) {
        checkOpen();
        if (id != null) languageIds.add(id);
    }

    public synchronized void registerLanguages(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(languageIds::add);
    }

    public synchronized void registerMovie(Long id) {
        checkOpen();
        if (id != null) movieIds.add(id);
    }

    public synchronized void registerMovies(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(movieIds::add);
    }

    public synchronized void registerProjection(Long id) {
        checkOpen();
        if (id != null) projectionIds.add(id);
    }

    public synchronized void registerProjections(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(projectionIds::add);
    }

    public synchronized void registerMovieProjection(MovieProjectionId id) {
        checkOpen();
        if (id != null) movieProjectionIds.add(id);
    }

    public synchronized void registerMovieProjection(Long movieId, Long projectionId) {
        if (movieId != null && projectionId != null) {
            registerMovieProjection(new MovieProjectionId(movieId, projectionId));
        }
    }

    public synchronized void registerMovieRelease(MovieReleaseId id) {
        checkOpen();
        if (id != null) movieReleaseIds.add(id);
    }

    public synchronized void registerMovieRelease(Long movieId, Long movieReleaseId) {
        if (movieId != null && movieReleaseId != null) {
            registerMovieRelease(new MovieReleaseId(movieId, movieReleaseId));
        }
    }

    public synchronized void registerSchedule(Long id) {
        checkOpen();
        if (id != null) scheduleIds.add(id);
    }

    public synchronized void registerSchedules(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(scheduleIds::add);
    }

    public synchronized void registerScheduleMovieRelease(ScheduleMovieReleaseId id) {
        checkOpen();
        if (id != null) scheduleMovieReleaseIds.add(id);
    }

    public synchronized void registerScheduleMovieRelease(Long scheduleId, Long movieId, Long movieReleaseId) {
        if (scheduleId != null && movieId != null && movieReleaseId != null) {
            registerScheduleMovieRelease(new ScheduleMovieReleaseId(scheduleId, movieId, movieReleaseId));
        }
    }

    public synchronized void registerShow(Long id) {
        checkOpen();
        if (id != null) showIds.add(id);
    }

    public synchronized void registerShows(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(showIds::add);
    }

    public synchronized void registerShowSectionPrice(Long id) {
        checkOpen();
        if (id != null) showSectionPriceIds.add(id);
    }

    public synchronized void registerShowSectionPrices(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(showSectionPriceIds::add);
    }

    public synchronized void registerShowInventory(Long id) {
        checkOpen();
        if (id != null) showInventoryIds.add(id);
    }

    public synchronized void registerShowInventories(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(showInventoryIds::add);
    }

    public synchronized void registerBooking(Long id) {
        checkOpen();
        if (id != null) bookingIds.add(id);
    }

    public synchronized void registerBookings(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(bookingIds::add);
    }

    public synchronized void registerBookingSeat(Long id) {
        checkOpen();
        if (id != null) bookingSeatIds.add(id);
    }

    public synchronized void registerBookingSeats(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(bookingSeatIds::add);
    }

    public synchronized void registerPayment(Long id) {
        checkOpen();
        if (id != null) paymentIds.add(id);
    }

    public synchronized void registerPayments(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(paymentIds::add);
    }

    public synchronized void registerTicket(Long id) {
        checkOpen();
        if (id != null) ticketIds.add(id);
    }

    public synchronized void registerTickets(Collection<Long> ids) {
        checkOpen();
        if (ids != null) ids.stream().filter(Objects::nonNull).forEach(ticketIds::add);
    }

    public synchronized void registerRedisKey(String key) {
        checkOpen();
        if (key == null || key.isBlank()) {
            return;
        }
        assertSafeRedisDatabase();
        if (redisKeys.contains(key)) {
            return;
        }
        if (preExistingRedisKeys.contains(key) || isPreExistingOrUnverified(key)) {
            preExistingRedisKeys.add(key);
            log.warn("Refusing Redis fixture ownership for pre-existing or unverified key '{}'; teardown will preserve it.", key);
            return;
        }
        redisKeys.add(key);
    }

    public synchronized void registerRedisKeys(Collection<String> keys) {
        checkOpen();
        if (keys != null) {
            for (String key : keys) {
                registerRedisKey(key);
            }
        }
    }

    public synchronized void registerShowInventoryCache(Long showId) {
        checkOpen();
        if (showId == null) {
            return;
        }
        assertSafeRedisDatabase();
        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
        String genKey = BookingRedisKeys.inventoryGenerationKey(showId);

        boolean cacheOwned = redisKeys.contains(cacheKey);
        boolean genOwned = redisKeys.contains(genKey);
        if (cacheOwned && genOwned) {
            return;
        }

        boolean cacheBlocked = !cacheOwned && (preExistingRedisKeys.contains(cacheKey) || isPreExistingOrUnverified(cacheKey));
        boolean genBlocked = !genOwned && (preExistingRedisKeys.contains(genKey) || isPreExistingOrUnverified(genKey));
        if (cacheBlocked || genBlocked) {
            if (!cacheOwned) {
                preExistingRedisKeys.add(cacheKey);
            }
            if (!genOwned) {
                preExistingRedisKeys.add(genKey);
            }
            log.warn("Refusing Redis inventory cache ownership for show {} due to pre-existing or unverified key collision (cacheKey={}, genKey={}); teardown will preserve them.", showId, cacheKey, genKey);
            return;
        }

        if (!cacheOwned) {
            redisKeys.add(cacheKey);
        }
        if (!genOwned) {
            redisKeys.add(genKey);
        }
    }

    public synchronized void registerShowInventoryCaches(Collection<Long> showIds) {
        checkOpen();
        if (showIds != null) {
            for (Long showId : showIds) {
                if (showId != null) {
                    registerShowInventoryCache(showId);
                }
            }
        }
    }

    private void assertSafeRedisDatabase() {
        if (stringRedisTemplate == null) {
            return;
        }
        RedisConnectionFactory connectionFactory = stringRedisTemplate.getConnectionFactory();
        if (connectionFactory instanceof LettuceConnectionFactory lettuceFactory && lettuceFactory.getDatabase() == 0) {
            throw new IllegalStateException(
                    "Refusing Redis fixture operation against Redis DB 0 (historical baseline DB). Tests must use isolated Redis DB 1."
            );
        }
    }

    private boolean isPreExistingOrUnverified(String key) {
        if (stringRedisTemplate == null) {
            return false;
        }
        try {
            Boolean exists = stringRedisTemplate.hasKey(key);
            return !Boolean.FALSE.equals(exists);
        } catch (Exception ex) {
            log.warn("Unable to verify absence of Redis key '{}' during registration ({}); refusing ownership so teardown will not delete it.", key, ex.getMessage());
            return true;
        }
    }

    private Set<String> filterOwnedRedisKeys(Set<String> candidateKeys) {
        synchronized (this) {
            if (preExistingRedisKeys.isEmpty()) {
                return candidateKeys;
            }
            return candidateKeys.stream()
                    .filter(key -> !preExistingRedisKeys.contains(key))
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
    }

    public synchronized boolean hasRegisteredFixtures() {
        return !userIds.isEmpty() || !theatreIds.isEmpty() || !auditoriumIds.isEmpty()
                || !sectionIds.isEmpty() || !seatIds.isEmpty() || !certificateIds.isEmpty()
                || !genreIds.isEmpty() || !languageIds.isEmpty() || !movieIds.isEmpty()
                || !projectionIds.isEmpty() || !movieProjectionIds.isEmpty() || !movieReleaseIds.isEmpty()
                || !scheduleIds.isEmpty() || !scheduleMovieReleaseIds.isEmpty() || !showIds.isEmpty()
                || !showSectionPriceIds.isEmpty() || !showInventoryIds.isEmpty() || !bookingIds.isEmpty()
                || !bookingSeatIds.isEmpty() || !paymentIds.isEmpty() || !ticketIds.isEmpty()
                || !redisKeys.isEmpty();
    }

    private void checkOpen() {
        if (state == RegistryState.CLEANING) {
            throw new IllegalStateException("Cannot register fixture: registry has transitioned to state CLEANING. All worker threads must terminate before cleanup begins.");
        }
        if (state != RegistryState.OPEN) {
            throw new IllegalStateException("Cannot register fixture: registry is in state " + state + ". Registrations allowed only while OPEN.");
        }
    }

    private synchronized Snapshot takeSnapshot() {
        checkOpen();
        this.state = RegistryState.CLEANING;
        this.currentSnapshot = new Snapshot(
                Set.copyOf(userIds),
                Set.copyOf(theatreIds),
                Set.copyOf(auditoriumIds),
                Set.copyOf(sectionIds),
                Set.copyOf(seatIds),
                Set.copyOf(certificateIds),
                Set.copyOf(genreIds),
                Set.copyOf(languageIds),
                Set.copyOf(movieIds),
                Set.copyOf(projectionIds),
                Set.copyOf(movieProjectionIds),
                Set.copyOf(movieReleaseIds),
                Set.copyOf(scheduleIds),
                Set.copyOf(scheduleMovieReleaseIds),
                Set.copyOf(showIds),
                Set.copyOf(showSectionPriceIds),
                Set.copyOf(showInventoryIds),
                Set.copyOf(bookingIds),
                Set.copyOf(bookingSeatIds),
                Set.copyOf(paymentIds),
                Set.copyOf(ticketIds),
                Set.copyOf(redisKeys)
        );
        return this.currentSnapshot;
    }

    // --- Teardown Execution ---

    public void cleanUp() {
        Snapshot snapshot;
        synchronized (this) {
            if (state == RegistryState.COMPLETED) {
                log.debug("cleanUp() called on already COMPLETED registry; ignoring.");
                return;
            }
            if (state == RegistryState.FAILED) {
                log.warn("cleanUp() called on FAILED registry; ignoring.");
                return;
            }
            if (state == RegistryState.CLEANING) {
                throw new IllegalStateException("cleanUp() is already in progress.");
            }
            snapshot = takeSnapshot();
        }

        if (snapshot.isEmpty()) {
            synchronized (this) {
                state = RegistryState.COMPLETED;
            }
            return;
        }

        // 1. Single-Transaction PostgreSQL Cleanup
        try {
            transactionTemplate.execute(status -> {
                try {
                    executeDeletions(snapshot);
                    return null;
                } catch (Exception ex) {
                    status.setRollbackOnly();
                    throw ex;
                }
            });
        } catch (Exception ex) {
            synchronized (this) {
                state = RegistryState.FAILED;
                failureException = ex;
            }
            log.error("PostgreSQL test fixture cleanup failed at stage {} ({})", failedStage, failedEntity, ex);
            throw new TestFixtureCleanupException(
                    failedStage,
                    failedEntity,
                    getRegisteredKeysForStage(failedStage, snapshot),
                    "PostgreSQL test fixture cleanup failed at stage " + failedStage + " (" + failedEntity + "): " + ex.getMessage(),
                    ex
            );
        }

        // 2. Decoupled Redis Key Cleanup
        Set<String> ownedRedisKeys = filterOwnedRedisKeys(snapshot.redisKeys());
        if (!ownedRedisKeys.isEmpty()) {
            if (stringRedisTemplate == null) {
                TestFixtureCleanupException ex = new TestFixtureCleanupException(
                        14,
                        "redis",
                        ownedRedisKeys,
                        "Redis fixture cleanup failed: StringRedisTemplate is null but " + ownedRedisKeys.size() + " Redis keys are registered"
                );
                synchronized (this) {
                    state = RegistryState.FAILED;
                    failedStage = 14;
                    failedEntity = "redis";
                    failureException = ex;
                }
                log.error("Redis test fixture cleanup failed: StringRedisTemplate is null but Redis keys are registered: {}", ownedRedisKeys);
                throw ex;
            }

            try {
                assertSafeRedisDatabase();
                stringRedisTemplate.delete(ownedRedisKeys);
                for (String key : ownedRedisKeys) {
                    Boolean exists = stringRedisTemplate.hasKey(key);
                    if (Boolean.TRUE.equals(exists)) {
                        throw new IllegalStateException("Redis fixture key still exists after delete: " + key);
                    }
                }
            } catch (RedisConnectionFailureException ex) {
                synchronized (this) {
                    state = RegistryState.FAILED;
                    failedStage = 14;
                    failedEntity = "redis";
                    failureException = ex;
                }
                log.error("Redis test fixture cleanup failed due to connection error for keys: {}", ownedRedisKeys, ex);
                throw new TestFixtureCleanupException(
                        14,
                        "redis",
                        ownedRedisKeys,
                        "Redis fixture cleanup failed due to connection error: " + ex.getMessage(),
                        ex
                );
            } catch (Exception ex) {
                synchronized (this) {
                    state = RegistryState.FAILED;
                    failedStage = 14;
                    failedEntity = "redis";
                    failureException = ex;
                }
                log.error("Redis test fixture cleanup failed for keys: {}", ownedRedisKeys, ex);
                throw new TestFixtureCleanupException(
                        14,
                        "redis",
                        ownedRedisKeys,
                        "Redis fixture cleanup failed: " + ex.getMessage(),
                        ex
                );
            }
        }

        // 3. Mark COMPLETED and clear internal collections
        synchronized (this) {
            state = RegistryState.COMPLETED;
            clearInternalCollections();
        }
    }

    public synchronized boolean isPostgreSqlCleaned() {
        return state == RegistryState.COMPLETED || (state == RegistryState.FAILED && failedStage == 14);
    }

    public synchronized void retryRedisCleanUp() {
        // 1. Verify precondition
        if (state != RegistryState.FAILED || failedStage != 14) {
            throw new IllegalStateException("retryRedisCleanUp() is permitted only when registry is in state FAILED at stage 14 (redis). Current state: " + state + ", stage: " + failedStage);
        }

        // State B: Missing snapshot is an invalid recovery state
        if (currentSnapshot == null) {
            throw new IllegalStateException("Cannot retry Redis cleanup: currentSnapshot is null. Diagnostic state preserved.");
        }

        // State A: Empty owned-key snapshot requires no Redis contact
        Set<String> ownedRedisKeys = filterOwnedRedisKeys(currentSnapshot.redisKeys());
        if (ownedRedisKeys.isEmpty()) {
            state = RegistryState.COMPLETED;
            clearInternalCollections();
            failedStage = -1;
            failedEntity = null;
            failureException = null;
            return;
        }

        // State C: Registered keys exist, but StringRedisTemplate is unavailable
        if (stringRedisTemplate == null) {
            throw new TestFixtureCleanupException(14, "redis", ownedRedisKeys,
                    "Cannot retry Redis cleanup: StringRedisTemplate is not available but Redis keys are registered: " + ownedRedisKeys,
                    failureException);
        }

        // State D: Redis available; delete only registered keys and verify absence using supported hasKey()
        try {
            assertSafeRedisDatabase();
            stringRedisTemplate.delete(ownedRedisKeys);
            for (String key : ownedRedisKeys) {
                Boolean exists = stringRedisTemplate.hasKey(key);
                if (Boolean.TRUE.equals(exists)) {
                    throw new IllegalStateException("Redis fixture key still exists after delete: " + key);
                }
            }

            log.info("Successfully cleaned up and verified {} Redis keys on retry", ownedRedisKeys.size());
            state = RegistryState.COMPLETED;
            clearInternalCollections();
            failedStage = -1;
            failedEntity = null;
            failureException = null;
        } catch (Exception ex) {
            log.error("Redis retry cleanup failed for keys: {}", ownedRedisKeys, ex);
            TestFixtureCleanupException cleanupEx = new TestFixtureCleanupException(
                    14, "redis", ownedRedisKeys,
                    "Redis retry cleanup failed: " + ex.getMessage(), ex);
            // Do not call initCause() on cleanupEx because constructor already set cause 'ex'.
            // Preserve original failure via suppressed exception:
            if (failureException != null && failureException != ex) {
                cleanupEx.addSuppressed(failureException);
            }
            throw cleanupEx;
        }
    }

    private void executeDeletions(Snapshot snapshot) {
        // Stage 1: tickets, payments, booking_seats, movie_genre, movie_posters, movie_trailers
        failedStage = 1;
        failedEntity = "tickets";
        deleteIn("tickets", "ticket_id", snapshot.ticketIds());
        deleteIn("tickets", "booking_id", snapshot.bookingIds()); // Whitelist Op 4
        deleteIn("tickets", "show_id", snapshot.showIds());       // Whitelist Op 5

        failedEntity = "payments";
        deleteIn("payments", "payment_id", snapshot.paymentIds());
        deleteIn("payments", "booking_id", snapshot.bookingIds()); // Whitelist Op 6

        failedEntity = "booking_seats";
        deleteIn("booking_seats", "booking_seat_id", snapshot.bookingSeatIds());
        deleteIn("booking_seats", "booking_id", snapshot.bookingIds()); // Whitelist Op 7
        deleteIn("booking_seats", "show_id", snapshot.showIds());       // Whitelist Op 8

        failedEntity = "movie_genre";
        deleteIn("movie_genre", "movie_id", snapshot.movieIds()); // Whitelist Op 3
        deleteIn("movie_genre", "genre_id", snapshot.genreIds());

        failedEntity = "movie_posters";
        deleteIn("movie_posters", "movie_id", snapshot.movieIds()); // Whitelist Op 1

        failedEntity = "movie_trailers";
        deleteIn("movie_trailers", "movie_id", snapshot.movieIds()); // Whitelist Op 2

        // Stage 2: bookings, show_inventory, show_section_prices
        failedStage = 2;
        failedEntity = "bookings";
        deleteIn("bookings", "booking_id", snapshot.bookingIds());

        failedEntity = "show_inventory";
        deleteIn("show_inventory", "show_inventory_id", snapshot.showInventoryIds());
        deleteIn("show_inventory", "show_id", snapshot.showIds()); // Whitelist Op 9

        failedEntity = "show_section_prices";
        deleteIn("show_section_prices", "price_id", snapshot.showSectionPriceIds());
        deleteIn("show_section_prices", "show_id", snapshot.showIds()); // Whitelist Op 10

        // Stage 3: shows
        failedStage = 3;
        failedEntity = "shows";
        deleteIn("shows", "show_id", snapshot.showIds());

        // Stage 4: schedule_movie_release
        failedStage = 4;
        failedEntity = "schedule_movie_release";
        if (!snapshot.scheduleMovieReleaseIds().isEmpty()) {
            for (ScheduleMovieReleaseId id : snapshot.scheduleMovieReleaseIds()) {
                jdbcTemplate.update(
                        "DELETE FROM schedule_movie_release WHERE schedule_id = ? AND movie_id = ? AND movie_release_id = ?",
                        id.getScheduleId(), id.getMovieId(), id.getMovieReleaseId()
                );
            }
        }
        deleteIn("schedule_movie_release", "schedule_id", snapshot.scheduleIds()); // Whitelist Op 11
        deleteIn("schedule_movie_release", "movie_id", snapshot.movieIds());
        if (!snapshot.movieReleaseIds().isEmpty()) {
            for (MovieReleaseId id : snapshot.movieReleaseIds()) {
                jdbcTemplate.update(
                        "DELETE FROM schedule_movie_release WHERE movie_id = ? AND movie_release_id = ?",
                        id.getMovieId(), id.getMovieReleaseId()
                );
            }
        }

        // Stage 5: schedules, movie_projection
        failedStage = 5;
        failedEntity = "schedules";
        deleteIn("schedules", "schedule_id", snapshot.scheduleIds());
        deleteIn("schedules", "theatre_id", snapshot.theatreIds()); // Whitelist Op 13

        failedEntity = "movie_projection";
        if (!snapshot.movieProjectionIds().isEmpty()) {
            for (MovieProjectionId id : snapshot.movieProjectionIds()) {
                jdbcTemplate.update(
                        "DELETE FROM movie_projection WHERE movie_id = ? AND projection_id = ?",
                        id.getMovieId(), id.getProjectionId()
                );
            }
        }
        deleteIn("movie_projection", "movie_id", snapshot.movieIds()); // Whitelist Op 12
        deleteIn("movie_projection", "projection_id", snapshot.projectionIds());

        // Stage 6: movie_releases
        failedStage = 6;
        failedEntity = "movie_releases";
        if (!snapshot.movieReleaseIds().isEmpty()) {
            for (MovieReleaseId id : snapshot.movieReleaseIds()) {
                jdbcTemplate.update(
                        "DELETE FROM movie_releases WHERE movie_id = ? AND movie_release_id = ?",
                        id.getMovieId(), id.getMovieReleaseId()
                );
            }
        }
        deleteIn("movie_releases", "movie_id", snapshot.movieIds()); // Whitelist Op 14
        deleteIn("movie_releases", "certificate_id", snapshot.certificateIds());
        deleteIn("movie_releases", "language_id", snapshot.languageIds());

        // Stage 7: movies, projections
        failedStage = 7;
        failedEntity = "movies";
        deleteIn("movies", "movie_id", snapshot.movieIds());

        failedEntity = "projections";
        deleteIn("projections", "projection_id", snapshot.projectionIds());

        // Stage 8: certificates, genres, languages
        failedStage = 8;
        failedEntity = "certificates";
        deleteIn("certificates", "certificate_id", snapshot.certificateIds());

        failedEntity = "genres";
        deleteIn("genres", "genre_id", snapshot.genreIds());

        failedEntity = "languages";
        deleteIn("languages", "language_id", snapshot.languageIds());

        // Stage 9: seats
        failedStage = 9;
        failedEntity = "seats";
        deleteIn("seats", "seat_id", snapshot.seatIds());
        deleteIn("seats", "auditorium_id", snapshot.auditoriumIds()); // Whitelist Op 15
        deleteIn("seats", "section_id", snapshot.sectionIds());
        if (!snapshot.theatreIds().isEmpty()) {
            namedJdbcTemplate.update(
                    "DELETE FROM seats WHERE auditorium_id IN (SELECT auditorium_id FROM auditoriums WHERE theatre_id IN (:theatreIds))",
                    Collections.singletonMap("theatreIds", snapshot.theatreIds())
            );
        }

        // Stage 10: sections
        failedStage = 10;
        failedEntity = "sections";
        deleteIn("sections", "section_id", snapshot.sectionIds());
        deleteIn("sections", "auditorium_id", snapshot.auditoriumIds()); // Whitelist Op 16
        if (!snapshot.theatreIds().isEmpty()) {
            namedJdbcTemplate.update(
                    "DELETE FROM sections WHERE auditorium_id IN (SELECT auditorium_id FROM auditoriums WHERE theatre_id IN (:theatreIds))",
                    Collections.singletonMap("theatreIds", snapshot.theatreIds())
            );
        }

        // Stage 11: auditoriums
        failedStage = 11;
        failedEntity = "auditoriums";
        deleteIn("auditoriums", "auditorium_id", snapshot.auditoriumIds());
        deleteIn("auditoriums", "theatre_id", snapshot.theatreIds()); // Whitelist Op 17

        // Stage 12: theatres
        failedStage = 12;
        failedEntity = "theatres";
        deleteIn("theatres", "theatre_id", snapshot.theatreIds());

        // Stage 13: users
        failedStage = 13;
        failedEntity = "users";
        deleteIn("users", "user_id", snapshot.userIds());
    }

    private int deleteIn(String table, String column, Collection<?> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        Collection<?> filtered = ids.stream().filter(Objects::nonNull).toList();
        if (filtered.isEmpty()) {
            return 0;
        }
        String sql = "DELETE FROM " + table + " WHERE " + column + " IN (:ids)";
        return namedJdbcTemplate.update(sql, Collections.singletonMap("ids", filtered));
    }

    private Set<?> getRegisteredKeysForStage(int stage, Snapshot snapshot) {
        if (snapshot == null) return Collections.emptySet();
        return switch (stage) {
            case 1 -> !snapshot.ticketIds().isEmpty() ? snapshot.ticketIds()
                    : !snapshot.paymentIds().isEmpty() ? snapshot.paymentIds()
                    : !snapshot.bookingSeatIds().isEmpty() ? snapshot.bookingSeatIds()
                    : snapshot.movieIds();
            case 2 -> !snapshot.bookingIds().isEmpty() ? snapshot.bookingIds()
                    : !snapshot.showInventoryIds().isEmpty() ? snapshot.showInventoryIds()
                    : snapshot.showSectionPriceIds();
            case 3 -> snapshot.showIds();
            case 4 -> !snapshot.scheduleMovieReleaseIds().isEmpty() ? snapshot.scheduleMovieReleaseIds()
                    : snapshot.scheduleIds();
            case 5 -> !snapshot.scheduleIds().isEmpty() ? snapshot.scheduleIds()
                    : snapshot.movieProjectionIds();
            case 6 -> snapshot.movieReleaseIds();
            case 7 -> !snapshot.movieIds().isEmpty() ? snapshot.movieIds() : snapshot.projectionIds();
            case 8 -> !snapshot.certificateIds().isEmpty() ? snapshot.certificateIds()
                    : !snapshot.genreIds().isEmpty() ? snapshot.genreIds()
                    : snapshot.languageIds();
            case 9 -> snapshot.seatIds();
            case 10 -> snapshot.sectionIds();
            case 11 -> snapshot.auditoriumIds();
            case 12 -> snapshot.theatreIds();
            case 13 -> snapshot.userIds();
            case 14 -> snapshot.redisKeys();
            default -> Collections.emptySet();
        };
    }

    private void clearInternalCollections() {
        userIds.clear();
        theatreIds.clear();
        auditoriumIds.clear();
        sectionIds.clear();
        seatIds.clear();
        certificateIds.clear();
        genreIds.clear();
        languageIds.clear();
        movieIds.clear();
        projectionIds.clear();
        movieProjectionIds.clear();
        movieReleaseIds.clear();
        scheduleIds.clear();
        scheduleMovieReleaseIds.clear();
        showIds.clear();
        showSectionPriceIds.clear();
        showInventoryIds.clear();
        bookingIds.clear();
        bookingSeatIds.clear();
        paymentIds.clear();
        ticketIds.clear();
        redisKeys.clear();
    }

    // --- Unmodifiable Collection Views for Inspection ---

    public synchronized Set<Long> getUserIds() { return Collections.unmodifiableSet(userIds); }
    public synchronized Set<Long> getTheatreIds() { return Collections.unmodifiableSet(theatreIds); }
    public synchronized Set<Long> getAuditoriumIds() { return Collections.unmodifiableSet(auditoriumIds); }
    public synchronized Set<Long> getSectionIds() { return Collections.unmodifiableSet(sectionIds); }
    public synchronized Set<Long> getSeatIds() { return Collections.unmodifiableSet(seatIds); }
    public synchronized Set<Long> getCertificateIds() { return Collections.unmodifiableSet(certificateIds); }
    public synchronized Set<Long> getGenreIds() { return Collections.unmodifiableSet(genreIds); }
    public synchronized Set<Long> getLanguageIds() { return Collections.unmodifiableSet(languageIds); }
    public synchronized Set<Long> getMovieIds() { return Collections.unmodifiableSet(movieIds); }
    public synchronized Set<Long> getProjectionIds() { return Collections.unmodifiableSet(projectionIds); }
    public synchronized Set<MovieProjectionId> getMovieProjectionIds() { return Collections.unmodifiableSet(movieProjectionIds); }
    public synchronized Set<MovieReleaseId> getMovieReleaseIds() { return Collections.unmodifiableSet(movieReleaseIds); }
    public synchronized Set<Long> getScheduleIds() { return Collections.unmodifiableSet(scheduleIds); }
    public synchronized Set<ScheduleMovieReleaseId> getScheduleMovieReleaseIds() { return Collections.unmodifiableSet(scheduleMovieReleaseIds); }
    public synchronized Set<Long> getShowIds() { return Collections.unmodifiableSet(showIds); }
    public synchronized Set<Long> getShowSectionPriceIds() { return Collections.unmodifiableSet(showSectionPriceIds); }
    public synchronized Set<Long> getShowInventoryIds() { return Collections.unmodifiableSet(showInventoryIds); }
    public synchronized Set<Long> getBookingIds() { return Collections.unmodifiableSet(bookingIds); }
    public synchronized Set<Long> getBookingSeatIds() { return Collections.unmodifiableSet(bookingSeatIds); }
    public synchronized Set<Long> getPaymentIds() { return Collections.unmodifiableSet(paymentIds); }
    public synchronized Set<Long> getTicketIds() { return Collections.unmodifiableSet(ticketIds); }
    public synchronized Set<String> getRedisKeys() { return Collections.unmodifiableSet(redisKeys); }
    public synchronized Set<String> getPreExistingRedisKeys() { return Collections.unmodifiableSet(preExistingRedisKeys); }
}
