package com.cineswift.test.guard;

import com.cineswift.Application;
import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.dto.inventory.ShowInventoryResponse;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowInventoryService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.LanguageRepository;
import com.cineswift.movie.internal.repository.MovieProjectionRepository;
import com.cineswift.movie.internal.repository.MovieReleaseRepository;
import com.cineswift.movie.internal.repository.MovieRepository;
import com.cineswift.movie.internal.repository.ProjectionRepository;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Seat;
import com.cineswift.theatre.internal.model.Section;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.SeatRepository;
import com.cineswift.theatre.internal.repository.SectionRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.env.MockEnvironment;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class TestRedisSafetyGuardTest {

    @Nested
    @DisplayName("Unit & Bootstrap Tests: Fail-Closed Redis Isolation Guards")
    class UnitAndBootstrapTests {

        private final TestRedisSafetyGuard guard = new TestRedisSafetyGuard();

        @Test
        @DisplayName("EnvironmentInitializer rejects missing, blank, non-numeric, DB 0, and non-1 values")
        void environmentInitializerRejectsUnsafeConfigurations() {
            MockEnvironment missing = new MockEnvironment();
            assertThatThrownBy(() -> TestRedisSafetyEnvironmentInitializer.validateEnvironment(missing))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("must be explicitly set");

            MockEnvironment blank = new MockEnvironment().withProperty("spring.data.redis.database", "   ");
            assertThatThrownBy(() -> TestRedisSafetyEnvironmentInitializer.validateEnvironment(blank))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("must be explicitly set");

            MockEnvironment nonNumeric = new MockEnvironment().withProperty("spring.data.redis.database", "abc");
            assertThatThrownBy(() -> TestRedisSafetyEnvironmentInitializer.validateEnvironment(nonNumeric))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("invalid non-integer value");

            MockEnvironment dbZero = new MockEnvironment().withProperty("spring.data.redis.database", "0");
            assertThatThrownBy(() -> TestRedisSafetyEnvironmentInitializer.validateEnvironment(dbZero))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Redis DB 0");

            MockEnvironment dbTwo = new MockEnvironment().withProperty("spring.data.redis.database", "2");
            assertThatThrownBy(() -> TestRedisSafetyEnvironmentInitializer.validateEnvironment(dbTwo))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Redis DB 2");
        }

        @Test
        @DisplayName("EnvironmentInitializer accepts isolated Redis DB 1")
        void environmentInitializerAcceptsDb1() {
            MockEnvironment dbOne = new MockEnvironment().withProperty("spring.data.redis.database", "1");
            assertThatCode(() -> TestRedisSafetyEnvironmentInitializer.validateEnvironment(dbOne))
                    .doesNotThrowAnyException();

            MockEnvironment dbOneTrimmed = new MockEnvironment().withProperty("spring.data.redis.database", " 1 ");
            assertThatCode(() -> TestRedisSafetyEnvironmentInitializer.validateEnvironment(dbOneTrimmed))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("BeanPostProcessor runs at HIGHEST_PRECEDENCE and rejects null, unverified, DB 0, and non-1 factories")
        void beanPostProcessorRejectsUnsafeFactories() {
            assertThat(guard.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);

            assertThatThrownBy(() -> TestRedisSafetyGuard.validateConnectionFactory(null, "nullFactory"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("is null");

            RedisConnectionFactory unknownFactory = mock(RedisConnectionFactory.class);
            assertThatThrownBy(() -> guard.postProcessAfterInitialization(unknownFactory, "unknownFactory"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("unverified RedisConnectionFactory");

            RedisStandaloneConfiguration db0Config = new RedisStandaloneConfiguration("localhost", 6379);
            db0Config.setDatabase(0);
            LettuceConnectionFactory db0Factory = new LettuceConnectionFactory(db0Config);

            assertThatThrownBy(() -> guard.postProcessBeforeInitialization(db0Factory, "redisConnectionFactory"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Redis DB 0");
            assertThatThrownBy(() -> guard.postProcessAfterInitialization(db0Factory, "redisConnectionFactory"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Redis DB 0");

            RedisStandaloneConfiguration db2Config = new RedisStandaloneConfiguration("localhost", 6379);
            db2Config.setDatabase(2);
            LettuceConnectionFactory db2Factory = new LettuceConnectionFactory(db2Config);

            assertThatThrownBy(() -> guard.postProcessAfterInitialization(db2Factory, "redisConnectionFactory"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Redis DB 2");

            RedisStandaloneConfiguration db1Config = new RedisStandaloneConfiguration("localhost", 6379);
            db1Config.setDatabase(1);
            LettuceConnectionFactory db1Factory = new LettuceConnectionFactory(db1Config);

            assertThat(guard.postProcessBeforeInitialization(db1Factory, "redisConnectionFactory"))
                    .isSameAs(db1Factory);
            assertThat(guard.postProcessAfterInitialization(db1Factory, "redisConnectionFactory"))
                    .isSameAs(db1Factory);
        }

        @Test
        @DisplayName("SpringApplicationBuilder rejects --spring.data.redis.database=0 and =2 overrides before context startup")
        void springApplicationBuilderRejectsUnsafeOverrides() {
            assertThatThrownBy(() -> runBootstrapWithRedisDb("0"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Redis DB 0");

            assertThatThrownBy(() -> runBootstrapWithRedisDb("2"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Redis DB 2");
        }

        @Test
        @DisplayName("ApplicationContext BeanPostProcessor blocks a RedisConnectionFactory bean configured for DB 0")
        void applicationContextRejectsDb0ConnectionFactoryBean() {
            try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
                ctx.register(TestRedisSafetyGuard.class, UnsafeDb0RedisConfig.class);
                assertThatThrownBy(ctx::refresh)
                        .isInstanceOf(BeanCreationException.class)
                        .rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("Redis DB 0");
            }
        }

        private void runBootstrapWithRedisDb(String databaseIndex) {
            ConfigurableApplicationContext context = null;
            try {
                context = new SpringApplicationBuilder(Application.class)
                        .web(WebApplicationType.NONE)
                        .run(
                                "--spring.data.redis.database=" + databaseIndex,
                                "--spring.main.lazy-initialization=true"
                        );
            } finally {
                if (context != null) {
                    context.close();
                }
            }
        }

        @Configuration
        static class UnsafeDb0RedisConfig {
            @Bean
            LettuceConnectionFactory unsafeRedisConnectionFactory() {
                RedisStandaloneConfiguration config = new RedisStandaloneConfiguration("localhost", 6379);
                config.setDatabase(0);
                return new LettuceConnectionFactory(config);
            }
        }
    }

    @Nested
    @SpringBootTest
    @DisplayName("Real Redis Integration Tests: DB 1 Isolation & Historical Key Preservation")
    class RealRedisIsolationIntegrationTests {

        @Autowired
        private RedisConnectionFactory redisConnectionFactory;

        @Autowired
        private StringRedisTemplate stringRedisTemplate;

        @Autowired
        private ShowInventoryService showInventoryService;

        @Autowired
        private HoldService holdService;

        @Autowired
        private ShowInventoryProvisioner showInventoryProvisioner;

        @Autowired
        private ShowSectionPriceRepository showSectionPriceRepository;

        @Autowired
        private UserRepository userRepository;

        @Autowired
        private TheatreRepository theatreRepository;

        @Autowired
        private AuditoriumRepository auditoriumRepository;

        @Autowired
        private SectionRepository sectionRepository;

        @Autowired
        private SeatRepository seatRepository;

        @Autowired
        private CertificateRepository certificateRepository;

        @Autowired
        private LanguageRepository languageRepository;

        @Autowired
        private ProjectionRepository projectionRepository;

        @Autowired
        private MovieRepository movieRepository;

        @Autowired
        private MovieProjectionRepository movieProjectionRepository;

        @Autowired
        private MovieReleaseRepository movieReleaseRepository;

        @Autowired
        private ScheduleRepository scheduleRepository;

        @Autowired
        private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;

        @Autowired
        private ShowRepository showRepository;

        @Autowired
        private Clock clock;

        @Autowired
        private ObjectProvider<TestFixtureRegistry> registryProvider;

        @Value("${spring.data.redis.host:localhost}")
        private String redisHost;

        @Value("${spring.data.redis.port:6379}")
        private int redisPort;

        @Test
        @DisplayName("Spring test context connects to isolated Redis DB 1")
        void activeSpringTestContextUsesIsolatedRedisDb1() {
            assertThat(redisConnectionFactory).isInstanceOf(LettuceConnectionFactory.class);
            LettuceConnectionFactory lettuceFactory = (LettuceConnectionFactory) redisConnectionFactory;
            assertThat(lettuceFactory.getDatabase()).isEqualTo(1);
        }

        @Test
        @DisplayName("Production writes/evictions write only to DB 1, never touch DB 0, and cleanUp removes owned keys even on test failure")
        void productionOperationsIsolateToDb1AndCleanUpAfterFailure() {
            long db0SizeBefore = readOnlyDb0Size();
            String probeKey = "cineswift:test:isolation-probe:" + UUID.randomUUID();
            assertThat(existsInDb0ReadOnly(probeKey)).isFalse();

            TestFixtureRegistry registry = registryProvider.getObject();
            String cacheKey = null;
            String genKey = null;
            String db0GenValueBefore = null;

            try {
                try {
                    String uid = UUID.randomUUID().toString().substring(0, 8);
                    User host = saveUser(registry, "Host " + uid, "host_" + uid + "@redisguard.com", UserRole.HOST);
                    User customer = saveUser(registry, "Cust " + uid, "cust_" + uid + "@redisguard.com", UserRole.CUSTOMER);

                    Theatre theatre = theatreRepository.save(Theatre.builder()
                            .theatreName("Guard Cinema " + uid)
                            .theatreLatitude(12.97)
                            .theatreLongitude(77.59)
                            .theatreStatus(TheatreStatus.ACTIVE)
                            .state("Karnataka")
                            .city("Bangalore")
                            .locality("MG Road")
                            .addressLine("1 Main")
                            .pincode("560001")
                            .ownerUserId(host.getUserId())
                            .build());
                    registry.registerTheatre(theatre.getTheatreId());

                    Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                            .theatre(theatre)
                            .auditoriumName("Screen 1")
                            .rows(5)
                            .columns(5)
                            .auditoriumStatus(AuditoriumStatus.ACTIVE)
                            .build());
                    registry.registerAuditorium(auditorium.getAuditoriumId());

                    Section section = sectionRepository.save(Section.builder()
                            .auditorium(auditorium)
                            .sectionName("GOLD")
                            .sectionStatus(SectionStatus.ACTIVE)
                            .build());
                    registry.registerSection(section.getSectionId());

                    Seat seat = seatRepository.save(Seat.builder()
                            .section(section)
                            .auditorium(auditorium)
                            .rowName("A")
                            .seatPosition(1)
                            .gridRow(0)
                            .gridCol(0)
                            .seatStatus(SeatStatus.ACTIVE)
                            .build());
                    registry.registerSeat(seat.getSeatId());

                    Language language = languageRepository.save(Language.builder().languageName("Lang " + uid).build());
                    registry.registerLanguage(language.getLanguageId());
                    Certificate certificate = certificateRepository.save(Certificate.builder()
                            .certificateSymbol("U " + uid)
                            .certificateDescription("Universal")
                            .build());
                    registry.registerCertificate(certificate.getCertificateId());
                    Movie movie = movieRepository.save(Movie.builder()
                            .movieTitle("Guard Movie " + uid)
                            .movieDescription("Desc")
                            .build());
                    registry.registerMovie(movie.getMovieId());
                    Projection projection = projectionRepository.save(Projection.builder()
                            .projectionName("2D " + uid)
                            .build());
                    registry.registerProjection(projection.getProjectionId());
                    movieProjectionRepository.save(MovieProjection.builder()
                            .id(new MovieProjectionId(movie.getMovieId(), projection.getProjectionId()))
                            .movie(movie)
                            .projection(projection)
                            .build());
                    registry.registerMovieProjection(movie.getMovieId(), projection.getProjectionId());
                    MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                            .id(new MovieReleaseId(movie.getMovieId(), 1L))
                            .movie(movie)
                            .language(language)
                            .certificate(certificate)
                            .movieDuration(120)
                            .releaseDate(LocalDate.now(clock).minusDays(1))
                            .build());
                    registry.registerMovieRelease(movie.getMovieId(), release.getId().getMovieReleaseId());

                    Schedule schedule = scheduleRepository.save(Schedule.builder()
                            .theatreId(theatre.getTheatreId())
                            .fromDate(LocalDate.now(clock))
                            .toDate(LocalDate.now(clock).plusDays(5))
                            .bookingStartDate(LocalDate.now(clock).minusDays(1))
                            .scheduleStatus(ScheduleStatus.ACTIVE)
                            .build());
                    registry.registerSchedule(schedule.getScheduleId());
                    scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                            .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId()))
                            .schedule(schedule)
                            .build());
                    registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId());

                    Show show = showRepository.save(Show.builder()
                            .scheduleId(schedule.getScheduleId())
                            .movieId(movie.getMovieId())
                            .movieReleaseId(release.getId().getMovieReleaseId())
                            .auditoriumId(auditorium.getAuditoriumId())
                            .projectionId(projection.getProjectionId())
                            .showDate(LocalDate.now(clock).plusDays(1))
                            .showStartTime(LocalTime.of(18, 0))
                            .showStatus(ShowStatus.SCHEDULED)
                            .build());
                    Long showId = show.getShowId();
                    registry.registerShow(showId);
                    registry.registerShowInventoryCache(showId);
                    registry.registerRedisKey(probeKey);

                    cacheKey = BookingRedisKeys.inventoryCacheKey(showId);
                    genKey = BookingRedisKeys.inventoryGenerationKey(showId);
                    db0GenValueBefore = readOnlyDb0Value(genKey);

                    showInventoryProvisioner.provisionInventoryForShow(showId, auditorium.getAuditoriumId());
                    showSectionPriceRepository.save(ShowSectionPrice.builder()
                            .showId(showId)
                            .sectionId(section.getSectionId())
                            .price(new BigDecimal("250.00"))
                            .build());

                    // Exercise real Redis writes & eviction on DB 1
                    stringRedisTemplate.opsForValue().set(probeKey, "db1-probe");
                    ShowInventoryResponse firstRead = showInventoryService.getShowInventory(showId);
                    assertThat(firstRead).isNotNull();
                    assertThat(stringRedisTemplate.hasKey(cacheKey)).isTrue();
                    assertThat(stringRedisTemplate.hasKey(genKey)).isTrue();

                    HoldResponse hold = holdService.acquireHold(showId, customer.getUserId(), List.of(seat.getSeatId()));
                    holdService.releaseHold(showId, hold.getHoldId(), customer.getUserId());
                    showInventoryService.getShowInventory(showId);

                    assertThat(stringRedisTemplate.hasKey(probeKey)).isTrue();
                    assertThat(stringRedisTemplate.hasKey(cacheKey)).isTrue();
                    assertThat(stringRedisTemplate.hasKey(genKey)).isTrue();

                    // Read-only DB 0 verification: zero leakage or mutation in historical DB 0
                    assertThat(existsInDb0ReadOnly(probeKey)).isFalse();
                    assertThat(readOnlyDb0Value(genKey)).isEqualTo(db0GenValueBefore);
                    assertThat(readOnlyDb0Size()).isEqualTo(db0SizeBefore);

                    // Simulate test failure mid-flight before teardown
                    throw new AssertionError("Simulated test failure to verify try/finally cleanup");
                } catch (AssertionError expectedFailure) {
                    assertThat(expectedFailure).hasMessageContaining("Simulated test failure");
                }
            } finally {
                registry.cleanUp();
            }

            assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
            assertThat(stringRedisTemplate.hasKey(probeKey)).isFalse();
            assertThat(stringRedisTemplate.hasKey(cacheKey)).isFalse();
            assertThat(stringRedisTemplate.hasKey(genKey)).isFalse();
            assertThat(readOnlyDb0Value(genKey)).isEqualTo(db0GenValueBefore);
            assertThat(readOnlyDb0Size()).isEqualTo(db0SizeBefore);
        }

        @Test
        @DisplayName("Pre-existing DB 1 keys and colliding show cache/gen keys are preserved untouched across cleanUp")
        void preExistingKeysInDb1ArePreservedAcrossCleanup() {
            String existingKey = "cineswift:test:preexisting:" + UUID.randomUUID();
            long collidingShowId = 999_888_777L;
            String collidingCacheKey = BookingRedisKeys.inventoryCacheKey(collidingShowId);
            String collidingGenKey = BookingRedisKeys.inventoryGenerationKey(collidingShowId);

            stringRedisTemplate.opsForValue().set(existingKey, "original-value");
            stringRedisTemplate.opsForValue().set(collidingGenKey, "original-gen-uuid");

            try {
                TestFixtureRegistry registry = registryProvider.getObject();

                registry.registerRedisKey(existingKey);
                registry.registerShowInventoryCache(collidingShowId);

                assertThat(registry.getRedisKeys()).isEmpty();
                assertThat(registry.getPreExistingRedisKeys())
                        .containsExactlyInAnyOrder(existingKey, collidingCacheKey, collidingGenKey);

                // Simulate a test writing cacheKey even after colliding genKey was detected
                stringRedisTemplate.opsForValue().set(collidingCacheKey, "colliding-cache-payload");

                registry.cleanUp();

                assertThat(registry.getState()).isEqualTo(TestFixtureRegistry.RegistryState.COMPLETED);
                assertThat(registry.getPreExistingRedisKeys())
                        .containsExactlyInAnyOrder(existingKey, collidingCacheKey, collidingGenKey);
                assertThat(stringRedisTemplate.opsForValue().get(existingKey)).isEqualTo("original-value");
                assertThat(stringRedisTemplate.opsForValue().get(collidingGenKey)).isEqualTo("original-gen-uuid");
                assertThat(stringRedisTemplate.opsForValue().get(collidingCacheKey)).isEqualTo("colliding-cache-payload");
            } finally {
                stringRedisTemplate.delete(List.of(existingKey, collidingCacheKey, collidingGenKey));
            }
        }

        @Test
        @DisplayName("Redis DB 1 Regression: Directly injected and generation keys are cleaned up, while unregistered keys are preserved")
        void testDirectlyInjectedAndGenerationKeysCleanedUpWhileUnregisteredPreserved() {
            String uid = UUID.randomUUID().toString().substring(0, 8);
            Long uniqueShowId = 999_777_000L + System.currentTimeMillis() % 10000;
            String cacheKey = BookingRedisKeys.inventoryCacheKey(uniqueShowId);
            String genKey = BookingRedisKeys.inventoryGenerationKey(uniqueShowId);
            String directInjectedKey = "cineswift:test:injected:" + uid;
            String unregisteredKey = "cineswift:test:unregistered:" + uid;

            try {
                TestFixtureRegistry registry = registryProvider.getObject();

                // 1. Register cache and directly injected keys before writing
                registry.registerShowInventoryCache(uniqueShowId);
                registry.registerRedisKey(directInjectedKey);

                // 2. Perform writes
                stringRedisTemplate.opsForValue().set(directInjectedKey, "injected-payload");
                stringRedisTemplate.opsForValue().set(cacheKey, "cache-payload");
                stringRedisTemplate.opsForValue().set(genKey, "gen-uuid");

                // 3. Write an unregistered key that the test does NOT register
                stringRedisTemplate.opsForValue().set(unregisteredKey, "unregistered-data");

                assertThat(stringRedisTemplate.hasKey(directInjectedKey)).isTrue();
                assertThat(stringRedisTemplate.hasKey(cacheKey)).isTrue();
                assertThat(stringRedisTemplate.hasKey(genKey)).isTrue();
                assertThat(stringRedisTemplate.hasKey(unregisteredKey)).isTrue();

                // 4. Teardown
                registry.cleanUp();

                // Registered keys are removed
                assertThat(stringRedisTemplate.hasKey(directInjectedKey)).isFalse();
                assertThat(stringRedisTemplate.hasKey(cacheKey)).isFalse();
                assertThat(stringRedisTemplate.hasKey(genKey)).isFalse();

                // Unregistered key is completely preserved
                assertThat(stringRedisTemplate.hasKey(unregisteredKey)).isTrue();
                assertThat(stringRedisTemplate.opsForValue().get(unregisteredKey)).isEqualTo("unregistered-data");
            } finally {
                // Ensure temporary unregistered key is cleaned up after assertion
                stringRedisTemplate.delete(List.of(directInjectedKey, cacheKey, genKey, unregisteredKey));
            }
        }

        @Test
        @DisplayName("Redis DB 1 Regression: Registry does not delete keys belonging to another test fixture")
        void testRegistryDoesNotDeleteKeysBelongingToAnotherFixture() {
            String uid = UUID.randomUUID().toString().substring(0, 8);
            String keyFixtureA = "cineswift:test:fixtureA:" + uid;
            String keyFixtureB = "cineswift:test:fixtureB:" + uid;

            try {
                TestFixtureRegistry registryA = registryProvider.getObject();
                TestFixtureRegistry registryB = registryProvider.getObject();

                registryA.registerRedisKey(keyFixtureA);
                registryB.registerRedisKey(keyFixtureB);

                stringRedisTemplate.opsForValue().set(keyFixtureA, "valA");
                stringRedisTemplate.opsForValue().set(keyFixtureB, "valB");

                // Teardown registry A
                registryA.cleanUp();

                // keyFixtureA is deleted
                assertThat(stringRedisTemplate.hasKey(keyFixtureA)).isFalse();

                // keyFixtureB is completely untouched and preserved
                assertThat(stringRedisTemplate.hasKey(keyFixtureB)).isTrue();
                assertThat(stringRedisTemplate.opsForValue().get(keyFixtureB)).isEqualTo("valB");

                // Teardown registry B
                registryB.cleanUp();
                assertThat(stringRedisTemplate.hasKey(keyFixtureB)).isFalse();
            } finally {
                stringRedisTemplate.delete(List.of(keyFixtureA, keyFixtureB));
            }
        }

        private User saveUser(TestFixtureRegistry registry, String name, String email, UserRole role) {
            User user = userRepository.save(User.builder()
                    .userFullName(name)
                    .userDob(LocalDate.of(1990, 1, 1))
                    .userEmail(email)
                    .passwordHash("$2a$10$dummyhashvalueforintegrationtestonly000000000000000000")
                    .userRole(role)
                    .userAccountStatus(UserAccountStatus.ACTIVE)
                    .build());
            registry.registerUser(user.getUserId());
            return user;
        }

        private boolean existsInDb0ReadOnly(String key) {
            return withReadOnlyDb0Template(template -> Boolean.TRUE.equals(template.hasKey(key)));
        }

        private String readOnlyDb0Value(String key) {
            return withReadOnlyDb0Template(template -> template.opsForValue().get(key));
        }

        private long readOnlyDb0Size() {
            return withReadOnlyDb0Template(template -> {
                Long size = template.execute((RedisConnection conn) -> conn.serverCommands().dbSize());
                return size != null ? size : -1L;
            });
        }

        private <T> T withReadOnlyDb0Template(java.util.function.Function<StringRedisTemplate, T> reader) {
            RedisStandaloneConfiguration config = new RedisStandaloneConfiguration(redisHost, redisPort);
            config.setDatabase(0);
            LettuceConnectionFactory db0Factory = new LettuceConnectionFactory(config);
            db0Factory.afterPropertiesSet();
            try {
                StringRedisTemplate db0Template = new StringRedisTemplate(db0Factory);
                db0Template.afterPropertiesSet();
                return reader.apply(db0Template);
            } finally {
                db0Factory.destroy();
            }
        }
    }
}
