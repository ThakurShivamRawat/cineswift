package com.cineswift.test.util;

import com.cineswift.booking.internal.redis.BookingRedisKeys;

import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TestFixtureRegistryTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private NamedParameterJdbcTemplate namedJdbcTemplate;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new TestFixtureRegistry(jdbcTemplate, namedJdbcTemplate, transactionTemplate, stringRedisTemplate);
    }

    @Test
    @DisplayName("Registry initializes in OPEN state with empty collections")
    void initialStateIsOpen() {
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.OPEN);
        assertThat(registry.getFailedStage()).isEqualTo(-1);
        assertThat(registry.getFailedEntity()).isNull();
        assertThat(registry.getFailureException()).isNull();
        assertThat(registry.hasRegisteredFixtures()).isFalse();
        assertThat(registry.getUserIds()).isEmpty();
    }

    @Test
    @DisplayName("Registration adds entity IDs correctly while OPEN")
    void registrationWhileOpen() {
        registry.registerUser(100L);
        registry.registerTheatre(200L);
        registry.registerAuditorium(300L);
        registry.registerSection(400L);
        registry.registerSeat(500L);
        registry.registerMovie(600L);
        registry.registerProjection(700L);
        registry.registerMovieProjection(600L, 700L);
        registry.registerMovieRelease(600L, 800L);
        registry.registerSchedule(900L);
        registry.registerScheduleMovieRelease(900L, 600L, 800L);
        registry.registerShow(1000L);
        registry.registerShowInventory(1100L);
        registry.registerShowSectionPrice(1200L);
        registry.registerBooking(1300L);
        registry.registerBookingSeat(1400L);
        registry.registerPayment(1500L);
        registry.registerTicket(1600L);
        registry.registerRedisKey("test:key:1");

        assertThat(registry.hasRegisteredFixtures()).isTrue();
        assertThat(registry.getUserIds()).containsExactly(100L);
        assertThat(registry.getTheatreIds()).containsExactly(200L);
        assertThat(registry.getMovieProjectionIds()).containsExactly(new MovieProjectionId(600L, 700L));
        assertThat(registry.getMovieReleaseIds()).containsExactly(new MovieReleaseId(600L, 800L));
        assertThat(registry.getScheduleMovieReleaseIds()).containsExactly(new ScheduleMovieReleaseId(900L, 600L, 800L));
        assertThat(registry.getRedisKeys()).containsExactly("test:key:1");
    }

    @Test
    @DisplayName("cleanUp on empty registry transitions directly to COMPLETED without invoking DB or Redis")
    void cleanUpEmptyRegistry() {
        registry.cleanUp();

        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        verify(transactionTemplate, never()).execute(any());
        verify(stringRedisTemplate, never()).delete(anyString());
    }

    @Test
    @DisplayName("Successful cleanup completes transaction, evicts Redis keys, transitions to COMPLETED, and clears collections")
    void cleanUpSuccessful() {
        registry.registerUser(101L);
        registry.registerMovie(202L);
        registry.registerRedisKey("show:inventory:1");

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        registry.cleanUp();

        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getUserIds()).isEmpty();
        assertThat(registry.getMovieIds()).isEmpty();
        assertThat(registry.getRedisKeys()).isEmpty();
        verify(stringRedisTemplate).delete(Set.of("show:inventory:1"));
    }

    @Test
    @DisplayName("Cleanup failure in PostgreSQL rolls back, marks FAILED, preserves registered IDs and snapshot, and throws exception")
    void cleanUpFailurePreservesState() {
        registry.registerUser(101L);
        registry.registerMovie(202L);

        TransactionStatus status = mock(TransactionStatus.class);
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(status);
        });
        when(namedJdbcTemplate.update(anyString(), anyMap())).thenThrow(new DataIntegrityViolationException("fk_violation_error"));

        assertThatThrownBy(() -> registry.cleanUp())
                .isInstanceOf(TestFixtureCleanupException.class)
                .hasMessageContaining("PostgreSQL test fixture cleanup failed")
                .hasCauseInstanceOf(DataIntegrityViolationException.class);

        verify(status).setRollbackOnly();
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
        assertThat(registry.getFailedStage()).isEqualTo(1);
        assertThat(registry.getFailedEntity()).isEqualTo("movie_genre");
        assertThat(registry.getFailureException()).isNotNull();

        // Registered state is PRESERVED for diagnostics
        assertThat(registry.getUserIds()).containsExactly(101L);
        assertThat(registry.getMovieIds()).containsExactly(202L);
        assertThat(registry.getCurrentSnapshot()).isNotNull();
        assertThat(registry.getCurrentSnapshot().userIds()).containsExactly(101L);
        assertThat(registry.getCurrentSnapshot().movieIds()).containsExactly(202L);
    }

    @Test
    @DisplayName("Late registration after cleanup has started throws IllegalStateException")
    void registrationAfterCleanupThrows() {
        registry.registerUser(101L);

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            // Attempt concurrent registration while CLEANING
            assertThatThrownBy(() -> registry.registerUser(999L))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Cannot register fixture: registry has transitioned to state CLEANING. All worker threads must terminate before cleanup begins.");
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        registry.cleanUp();
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
    }

    @Test
    @DisplayName("Redis outage test with zero Redis keys does not invoke StringRedisTemplate")
    void redisOutageSafeWhenNoRedisKeys() {
        registry.registerUser(101L); // Database fixture only

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        registry.cleanUp();

        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        verify(stringRedisTemplate, never()).delete(any(Collection.class));
    }

    @Test
    @DisplayName("Redis outage failure when Redis keys are registered transitions to FAILED and throws TestFixtureCleanupException")
    void redisOutageThrowsWhenKeysRegistered() {
        registry.registerRedisKey("inventory:show:99");

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        when(stringRedisTemplate.delete(any(Collection.class))).thenThrow(new RedisConnectionFailureException("Simulated Redis outage"));

        assertThatThrownBy(() -> registry.cleanUp())
                .isInstanceOf(TestFixtureCleanupException.class)
                .hasMessageContaining("Redis fixture cleanup failed due to connection error");

        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
        assertThat(registry.getFailedStage()).isEqualTo(14);
        assertThat(registry.getFailedEntity()).isEqualTo("redis");
        assertThat(registry.getRedisKeys()).containsExactly("inventory:show:99");
    }

    @Test
    @DisplayName("Concurrent registrations from multiple threads complete safely without missing fixtures")
    void concurrentRegistrations() throws InterruptedException {
        int threadCount = 10;
        int itemsPerThread = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        for (int t = 0; t < threadCount; t++) {
            final long threadOffset = (long) t * 1000;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    for (int i = 0; i < itemsPerThread; i++) {
                        registry.registerUser(threadOffset + i);
                    }
                } catch (InterruptedException ignored) {
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        boolean finished = doneLatch.await(5, TimeUnit.SECONDS);
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);

        assertThat(finished).isTrue();
        assertThat(registry.getUserIds()).hasSize(threadCount * itemsPerThread);
    }

    @Test
    @DisplayName("cleanUp() is idempotent when called on already COMPLETED registry")
    void cleanUpIdempotentWhenCompleted() {
        registry.cleanUp();
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);

        // Second call should return cleanly without error
        registry.cleanUp();
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        verify(transactionTemplate, never()).execute(any());
    }

    @Test
    @DisplayName("cleanUp() ignores invocation when already FAILED")
    void cleanUpIgnoredWhenFailed() {
        registry.registerUser(101L);
        when(transactionTemplate.execute(any())).thenThrow(new RuntimeException("DB down"));

        assertThatThrownBy(() -> registry.cleanUp()).isInstanceOf(TestFixtureCleanupException.class);
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);

        // Second call should log warning and return without executing deletions again
        registry.cleanUp();
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
    }

    @Test
    @DisplayName("cleanUp() throws IllegalStateException when already CLEANING")
    void cleanUpThrowsWhenAlreadyCleaning() {
        registry.registerUser(101L);
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            // Concurrent call to cleanUp while CLEANING
            assertThatThrownBy(() -> registry.cleanUp())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("cleanUp() is already in progress.");
            return null;
        });

        registry.cleanUp();
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
    }

    @Test
    @DisplayName("isPostgreSqlCleaned returns true only when COMPLETED or FAILED at stage 14")
    void isPostgreSqlCleanedStates() {
        assertThat(registry.isPostgreSqlCleaned()).isFalse();

        // 1. Stage 1 failure
        registry.registerUser(101L);
        when(transactionTemplate.execute(any())).thenThrow(new RuntimeException("DB down"));
        assertThatThrownBy(() -> registry.cleanUp()).isInstanceOf(TestFixtureCleanupException.class);
        assertThat(registry.isPostgreSqlCleaned()).isFalse();

        // 2. Stage 14 (Redis) failure
        org.mockito.Mockito.reset(transactionTemplate);
        TestFixtureRegistry redisFailedRegistry = new TestFixtureRegistry(jdbcTemplate, namedJdbcTemplate, transactionTemplate, stringRedisTemplate);
        redisFailedRegistry.registerRedisKey("cache:key");
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        when(stringRedisTemplate.delete(any(Collection.class))).thenThrow(new RedisConnectionFailureException("Redis down"));
        assertThatThrownBy(() -> redisFailedRegistry.cleanUp()).isInstanceOf(TestFixtureCleanupException.class);
        assertThat(redisFailedRegistry.getFailedStage()).isEqualTo(14);
        assertThat(redisFailedRegistry.isPostgreSqlCleaned()).isTrue();

        // 3. Completed
        TestFixtureRegistry completedRegistry = new TestFixtureRegistry(jdbcTemplate, namedJdbcTemplate, transactionTemplate, stringRedisTemplate);
        completedRegistry.cleanUp();
        assertThat(completedRegistry.isPostgreSqlCleaned()).isTrue();
    }

    @Test
    @DisplayName("retryRedisCleanUp rejects invalid states")
    void retryRedisCleanUpPreconditions() {
        // Calling when OPEN
        assertThatThrownBy(() -> registry.retryRedisCleanUp())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("retryRedisCleanUp() is permitted only when registry is in state FAILED at stage 14");

        // Calling when FAILED at stage 1
        registry.registerUser(101L);
        when(transactionTemplate.execute(any())).thenThrow(new RuntimeException("DB down"));
        assertThatThrownBy(() -> registry.cleanUp()).isInstanceOf(TestFixtureCleanupException.class);

        assertThatThrownBy(() -> registry.retryRedisCleanUp())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("retryRedisCleanUp() is permitted only when registry is in state FAILED at stage 14");
    }

    @Test
    @DisplayName("retryRedisCleanUp succeeds (State D) and verifies absence with hasKey")
    void retryRedisCleanUpSuccess() {
        registry.registerRedisKey("test:cache:key");
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        when(stringRedisTemplate.delete(any(Collection.class))).thenThrow(new RedisConnectionFailureException("Redis down"));

        assertThatThrownBy(() -> registry.cleanUp()).isInstanceOf(TestFixtureCleanupException.class);
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
        assertThat(registry.getFailedStage()).isEqualTo(14);

        // Setup mock for retry: delete succeeds and hasKey returns false (absent)
        org.mockito.Mockito.reset(stringRedisTemplate);
        when(stringRedisTemplate.hasKey("test:cache:key")).thenReturn(false);

        registry.retryRedisCleanUp();

        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getFailedStage()).isEqualTo(-1);
        assertThat(registry.getFailedEntity()).isNull();
        assertThat(registry.getFailureException()).isNull();
        assertThat(registry.getRedisKeys()).isEmpty();
        verify(stringRedisTemplate).delete(Set.of("test:cache:key"));
        verify(stringRedisTemplate).hasKey("test:cache:key");
    }

    @Test
    @DisplayName("retryRedisCleanUp fails (State D) if key still exists, preserving original failure as suppressed")
    void retryRedisCleanUpFailurePreservesSuppressed() {
        registry.registerRedisKey("test:cache:key");
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        RedisConnectionFailureException initialException = new RedisConnectionFailureException("Redis initial outage");
        when(stringRedisTemplate.delete(any(Collection.class))).thenThrow(initialException);

        assertThatThrownBy(() -> registry.cleanUp()).isInstanceOf(TestFixtureCleanupException.class);

        // Setup mock for retry: key still exists after delete
        org.mockito.Mockito.reset(stringRedisTemplate);
        when(stringRedisTemplate.hasKey("test:cache:key")).thenReturn(true);

        assertThatThrownBy(() -> registry.retryRedisCleanUp())
                .isInstanceOf(TestFixtureCleanupException.class)
                .hasMessageContaining("Redis retry cleanup failed")
                .satisfies(ex -> {
                    Throwable[] suppressed = ex.getSuppressed();
                    assertThat(suppressed).contains(initialException);
                });

        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
        assertThat(registry.getFailedStage()).isEqualTo(14);
    }

    @Test
    @DisplayName("cleanUp with registered Redis keys and null template transitions to FAILED stage 14 and preserves keys")
    void cleanUpRegisteredKeysNullTemplateFails() {
        TestFixtureRegistry registryNoRedis = new TestFixtureRegistry(jdbcTemplate, namedJdbcTemplate, transactionTemplate, null);
        registryNoRedis.registerRedisKey("cache:key:1");

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        assertThatThrownBy(registryNoRedis::cleanUp)
                .isInstanceOf(TestFixtureCleanupException.class)
                .hasMessageContaining("StringRedisTemplate is null but 1 Redis keys are registered");

        assertThat(registryNoRedis.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
        assertThat(registryNoRedis.getFailedStage()).isEqualTo(14);
        assertThat(registryNoRedis.getFailedEntity()).isEqualTo("redis");
        assertThat(registryNoRedis.getRedisKeys()).containsExactly("cache:key:1");
        assertThat(registryNoRedis.isPostgreSqlCleaned()).isTrue();
    }

    @Test
    @DisplayName("cleanUp fails if key still exists after Redis delete, preserving state and keys")
    void cleanUpKeyStillExistsFails() {
        registry.registerRedisKey("stubborn:key");

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        when(stringRedisTemplate.hasKey("stubborn:key")).thenReturn(true);

        assertThatThrownBy(() -> registry.cleanUp())
                .isInstanceOf(TestFixtureCleanupException.class)
                .hasMessageContaining("Redis fixture cleanup failed")
                .hasCauseInstanceOf(IllegalStateException.class);

        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
        assertThat(registry.getFailedStage()).isEqualTo(14);
        assertThat(registry.getRedisKeys()).containsExactly("stubborn:key");
        assertThat(registry.isPostgreSqlCleaned()).isTrue();
    }

    @Test
    @DisplayName("cleanUp does not report COMPLETED while registered Redis keys remain undeleted")
    void cleanUpDoesNotReportCompletedWhileKeysRemainUndeleted() {
        registry.registerRedisKey("undeleted:key");

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        when(stringRedisTemplate.delete(any(Collection.class))).thenThrow(new RedisConnectionFailureException("Connection refused"));

        assertThatThrownBy(() -> registry.cleanUp()).isInstanceOf(TestFixtureCleanupException.class);

        assertThat(registry.getState()).isNotEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
        assertThat(registry.getRedisKeys()).isNotEmpty();
    }

    @Test
    @DisplayName("retryRedisCleanUp fails (State C) if StringRedisTemplate is null")
    void retryRedisCleanUpStateCNoTemplate() {
        TestFixtureRegistry registryNoRedis = new TestFixtureRegistry(jdbcTemplate, namedJdbcTemplate, transactionTemplate, null);
        registryNoRedis.registerRedisKey("key:1");

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        // cleanUp naturally fails at stage 14 with null template:
        assertThatThrownBy(registryNoRedis::cleanUp).isInstanceOf(TestFixtureCleanupException.class);
        assertThat(registryNoRedis.getState()).isEqualTo(TestFixtureRegistry.RegistryState.FAILED);
        assertThat(registryNoRedis.getFailedStage()).isEqualTo(14);

        // Retrying with null template triggers State C:
        assertThatThrownBy(registryNoRedis::retryRedisCleanUp)
                .isInstanceOf(TestFixtureCleanupException.class)
                .hasMessageContaining("StringRedisTemplate is not available but Redis keys are registered");
    }

    @Test
    @DisplayName("registerShowInventoryCache registers exact production cache and generation keys and cleans them up")
    void registerShowInventoryCacheRegistersExactProductionKeysAndCleansUp() {
        registry.registerShowInventoryCache(null);
        assertThat(registry.getRedisKeys()).isEmpty();

        Long showId = 42L;
        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
        String genKey = BookingRedisKeys.inventoryGenerationKey(showId);

        registry.registerShowInventoryCache(showId);
        assertThat(registry.getRedisKeys()).containsExactlyInAnyOrder(cacheKey, genKey);

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        registry.cleanUp();

        verify(stringRedisTemplate).delete(any(Collection.class));
        verify(stringRedisTemplate, times(2)).hasKey(cacheKey);
        verify(stringRedisTemplate, times(2)).hasKey(genKey);
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getRedisKeys()).isEmpty();
    }

    @Test
    @DisplayName("registerRedisKey refuses ownership of pre-existing key and cleanUp never deletes it")
    void registerRedisKeyPreservesPreExistingKey() {
        String preExistingKey = "historical:key:101";
        when(stringRedisTemplate.hasKey(preExistingKey)).thenReturn(true);

        registry.registerRedisKey(preExistingKey);

        assertThat(registry.getRedisKeys()).doesNotContain(preExistingKey);
        assertThat(registry.getPreExistingRedisKeys()).containsExactly(preExistingKey);

        registry.cleanUp();

        verify(stringRedisTemplate, never()).delete(any(Collection.class));
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getPreExistingRedisKeys()).containsExactly(preExistingKey);
    }

    @Test
    @DisplayName("registerShowInventoryCache refuses both keys when inventory generation key already exists")
    void registerShowInventoryCachePreservesBothKeysWhenGenKeyPreExists() {
        Long collidingShowId = 2401L;
        String cacheKey = BookingRedisKeys.inventoryCacheKey(collidingShowId);
        String genKey = BookingRedisKeys.inventoryGenerationKey(collidingShowId);

        when(stringRedisTemplate.hasKey(cacheKey)).thenReturn(false);
        when(stringRedisTemplate.hasKey(genKey)).thenReturn(true);

        registry.registerShowInventoryCache(collidingShowId);

        assertThat(registry.getRedisKeys()).isEmpty();
        assertThat(registry.getPreExistingRedisKeys()).containsExactlyInAnyOrder(cacheKey, genKey);

        registry.cleanUp();

        verify(stringRedisTemplate, never()).delete(any(Collection.class));
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getPreExistingRedisKeys()).containsExactlyInAnyOrder(cacheKey, genKey);
    }

    @Test
    @DisplayName("registerRedisKey and registerShowInventoryCache fail closed on Redis DB 0")
    void failClosedOnRedisDbZero() {
        LettuceConnectionFactory dbZeroFactory = mock(LettuceConnectionFactory.class);
        when(dbZeroFactory.getDatabase()).thenReturn(0);
        when(stringRedisTemplate.getConnectionFactory()).thenReturn(dbZeroFactory);

        assertThatThrownBy(() -> registry.registerRedisKey("test:key"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Redis DB 0");

        assertThatThrownBy(() -> registry.registerShowInventoryCache(2401L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Redis DB 0");

        assertThat(registry.getRedisKeys()).isEmpty();
    }

    @Test
    @DisplayName("Regression 1: Test-created inventory generation key is registered and removed during teardown")
    void regression_testCreatedInventoryGenerationKeyRegisteredAndRemovedDuringTeardown() {
        Long showId = 9101L;
        String genKey = BookingRedisKeys.inventoryGenerationKey(showId);

        registry.registerShowInventoryCache(showId);
        assertThat(registry.getRedisKeys()).contains(genKey);

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        registry.cleanUp();

        verify(stringRedisTemplate).delete(argThat((Collection<String> col) -> col.contains(genKey)));
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getRedisKeys()).isEmpty();
    }

    @Test
    @DisplayName("Regression 2: Test-created inventory cache key is registered and removed during teardown")
    void regression_testCreatedInventoryCacheKeyRegisteredAndRemovedDuringTeardown() {
        Long showId = 9102L;
        String cacheKey = BookingRedisKeys.inventoryCacheKey(showId);

        registry.registerShowInventoryCache(showId);
        assertThat(registry.getRedisKeys()).contains(cacheKey);

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        registry.cleanUp();

        verify(stringRedisTemplate).delete(argThat((Collection<String> col) -> col.contains(cacheKey)));
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getRedisKeys()).isEmpty();
    }

    @Test
    @DisplayName("Regression 3: Directly injected test keys are registered before insertion and removed during teardown")
    void regression_directlyInjectedKeyRegisteredBeforeInsertionAndRemovedDuringTeardown() {
        String injectedKey = "cineswift:test:direct:key_" + System.currentTimeMillis();

        registry.registerRedisKey(injectedKey);
        assertThat(registry.getRedisKeys()).contains(injectedKey);

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        registry.cleanUp();

        verify(stringRedisTemplate).delete(argThat((Collection<String> col) -> col.contains(injectedKey)));
        assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
        assertThat(registry.getRedisKeys()).isEmpty();
    }

    @Test
    @DisplayName("Regression 4: Keys that existed before a test are preserved")
    void regression_keysExistedBeforeTestArePreserved() {
        String preExistingKey = "cineswift:test:preexisting:key_42";
        when(stringRedisTemplate.hasKey(preExistingKey)).thenReturn(true);

        registry.registerRedisKey(preExistingKey);

        assertThat(registry.getRedisKeys()).doesNotContain(preExistingKey);
        assertThat(registry.getPreExistingRedisKeys()).contains(preExistingKey);

        registry.cleanUp();

        verify(stringRedisTemplate, never()).delete(any(Collection.class));
        assertThat(registry.getPreExistingRedisKeys()).contains(preExistingKey);
    }

    @Test
    @DisplayName("Regression 5: Unregistered or unverified keys are preserved")
    void regression_unregisteredOrUnverifiedKeysArePreserved() {
        String unverifiedKey = "cineswift:test:unverified:key_99";
        when(stringRedisTemplate.hasKey(unverifiedKey)).thenThrow(new RedisConnectionFailureException("Verification failed"));

        registry.registerRedisKey(unverifiedKey);

        // Refused ownership and preserved in preExistingRedisKeys
        assertThat(registry.getRedisKeys()).doesNotContain(unverifiedKey);
        assertThat(registry.getPreExistingRedisKeys()).contains(unverifiedKey);

        registry.cleanUp();

        verify(stringRedisTemplate, never()).delete(any(Collection.class));
    }

    @Test
    @DisplayName("Regression 6: The registry does not delete keys belonging to another test fixture")
    void regression_registryDoesNotDeleteKeysBelongingToAnotherTestFixture() {
        TestFixtureRegistry registryA = new TestFixtureRegistry(jdbcTemplate, namedJdbcTemplate, transactionTemplate, stringRedisTemplate);
        TestFixtureRegistry registryB = new TestFixtureRegistry(jdbcTemplate, namedJdbcTemplate, transactionTemplate, stringRedisTemplate);

        String keyA = "cineswift:test:fixture:A";
        String keyB = "cineswift:test:fixture:B";

        registryA.registerRedisKey(keyA);
        registryB.registerRedisKey(keyB);

        assertThat(registryA.getRedisKeys()).containsExactly(keyA);
        assertThat(registryB.getRedisKeys()).containsExactly(keyB);

        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        // Clean up registry A only
        registryA.cleanUp();

        // Registry A only deleted its own key
        verify(stringRedisTemplate).delete(argThat((Collection<String> col) -> col.contains(keyA) && !col.contains(keyB)));
        assertThat(registryA.getRedisKeys()).isEmpty();

        // Registry B still owns keyB untouched
        assertThat(registryB.getRedisKeys()).containsExactly(keyB);
    }
}
