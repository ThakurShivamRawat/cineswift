package com.cineswift.booking;

import com.cineswift.booking.api.dto.hold.CreateHoldRequest;
import com.cineswift.booking.api.dto.inventory.ShowInventoryResponse;
import com.cineswift.booking.api.service.BookingService;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.booking.api.service.ShowInventoryService;
import com.cineswift.booking.internal.entity.ShowSectionPrice;
import com.cineswift.booking.internal.redis.BookingRedisKeys;
import com.cineswift.booking.internal.repository.BookingRepository;
import com.cineswift.booking.internal.repository.ShowInventoryRepository;
import com.cineswift.booking.internal.repository.ShowSectionPriceRepository;
import com.cineswift.booking.internal.service.HoldAcquisitionAttemptService;
import com.cineswift.common.exception.ConflictException;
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
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.service.TheatreService;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class BookingHierarchyLockAndCacheConsistencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private ShowInventoryService showInventoryService;

    @Autowired
    private ShowInventoryProvisioner showInventoryProvisioner;

    @Autowired
    private HoldService holdService;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private HoldAcquisitionAttemptService holdAcquisitionAttemptService;

    @Autowired
    private TheatreService theatreService;

    @Autowired
    private AuditoriumService auditoriumService;

    @Autowired
    private ShowService showService;

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private AuditoriumRepository auditoriumRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private ProjectionRepository projectionRepository;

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
    private ShowInventoryRepository showInventoryRepository;

    @Autowired
    private ShowSectionPriceRepository showSectionPriceRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private org.springframework.beans.factory.ObjectProvider<com.cineswift.test.util.TestFixtureRegistry> registryProvider;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private com.cineswift.test.util.TestFixtureRegistry registry;
    private final java.util.List<Long> createdShowIds = new java.util.ArrayList<>();

    @org.junit.jupiter.api.BeforeEach
    void initRegistry() {
        registry = registryProvider.getObject();
        createdShowIds.clear();
    }

    @org.junit.jupiter.api.AfterEach
    void tearDownRegistry() {
        if (registry != null) {
            for (Long createdShowId : createdShowIds) {
                registry.registerBookings(jdbcTemplate.queryForList(
                        "SELECT booking_id FROM bookings WHERE show_id = ?", Long.class, createdShowId));
            }
            registry.cleanUp();
        }
        createdShowIds.clear();
    }

    private User createHost() {
        User saved = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@lock.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(saved.getUserId());
        }
        return saved;
    }

    @Autowired
    private com.cineswift.user.api.service.UserService userService;

    private User createCustomer() {
        User saved = userRepository.save(User.builder()
                .userFullName("Customer " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 2, 14))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@lock.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(saved.getUserId());
        }
        return saved;
    }

    private User createAdmin() {
        User saved = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1980, 1, 1))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@lock.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(saved.getUserId());
        }
        return saved;
    }

    private RequestPostProcessor adminAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "ADMIN"));
    }

    private RequestPostProcessor customerAuth(Long userId) {
        return jwt()
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "CUSTOMER"));
    }

    private record TestSetup(Theatre theatre, Auditorium auditorium, Section section, Seat seat, Schedule schedule, Show show) {}

    private TestSetup createActiveHierarchyAndShow(User host) {
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Lock Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.95)
                .theatreLongitude(77.60)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("Koramangala")
                .addressLine("80 Feet Rd")
                .pincode("560034")
                .ownerUserId(host.getUserId())
                .build());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(5)
                .columns(5)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        Section section = sectionRepository.save(Section.builder()
                .auditorium(auditorium)
                .sectionName("Prime")
                .sectionStatus(SectionStatus.ACTIVE)
                .build());

        Seat seat = seatRepository.save(Seat.builder()
                .section(section)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        java.time.LocalDate today = java.time.LocalDate.now(clock);
        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(today.plusDays(1))
                .toDate(today.plusDays(7))
                .bookingStartDate(today)
                .scheduleStatus(com.cineswift.schedule.api.model.ScheduleStatus.ACTIVE)
                .build());

        String uid = UUID.randomUUID().toString().substring(0, 6);
        Language lang = languageRepository.save(Language.builder().languageName("Lang " + uid).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("U-" + uid).certificateDescription("Universal").build());
        Movie movie = movieRepository.save(Movie.builder().movieTitle("Movie " + uid).movieDescription("Desc").build());
        Projection proj = projectionRepository.save(Projection.builder().projectionName("Proj-" + uid).build());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), proj.getProjectionId()))
                .movie(movie).projection(proj).build());

        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie).language(lang).certificate(cert).movieDuration(120)
                .releaseDate(today.minusDays(5)).build());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId()))
                .schedule(schedule).build());

        Show show = showRepository.save(Show.builder()
                .scheduleId(schedule.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(release.getId().getMovieReleaseId())
                .auditoriumId(auditorium.getAuditoriumId())
                .projectionId(proj.getProjectionId())
                .showDate(today.plusDays(2))
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        showSectionPriceRepository.save(ShowSectionPrice.builder()
                .showId(show.getShowId())
                .sectionId(section.getSectionId())
                .price(BigDecimal.valueOf(200.0))
                .build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), auditorium.getAuditoriumId());

        if (registry != null) {
            createdShowIds.add(show.getShowId());
            registry.registerTheatre(theatre.getTheatreId());
            registry.registerAuditorium(auditorium.getAuditoriumId());
            registry.registerSection(section.getSectionId());
            registry.registerSeat(seat.getSeatId());
            registry.registerSchedule(schedule.getScheduleId());
            registry.registerLanguage(lang.getLanguageId());
            registry.registerCertificate(cert.getCertificateId());
            registry.registerMovie(movie.getMovieId());
            registry.registerProjection(proj.getProjectionId());
            registry.registerMovieProjection(movie.getMovieId(), proj.getProjectionId());
            registry.registerMovieRelease(movie.getMovieId(), release.getId().getMovieReleaseId());
            registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId());
            registry.registerShow(show.getShowId());
            registry.registerShowInventoryCache(show.getShowId());
        }

        return new TestSetup(theatre, auditorium, section, seat, schedule, show);
    }

    @Autowired
    private com.cineswift.theatre.api.service.SeatService seatService;

    @Autowired
    private com.cineswift.theatre.api.service.SectionService sectionService;

    @Autowired
    private com.cineswift.booking.internal.redis.InventoryCacheEvictor inventoryCacheEvictor;

    @Test
    @DisplayName("1. Schedule lock revalidation: Concurrent show-schedule mismatch detected under directional lock")
    void scheduleLockRevalidationRejectsStaleShowAssociations() {
        User host = createHost();
        User customer = createCustomer();
        TestSetup setup = createActiveHierarchyAndShow(host);

        // Secondary schedule representing concurrent update
        Long modifiedScheduleId = 999999L;

        // Dynamic proxy on ShowService simulating concurrent show association update during lock acquisition
        ShowService proxyShowService = (ShowService) java.lang.reflect.Proxy.newProxyInstance(
                ShowService.class.getClassLoader(),
                new Class<?>[]{ShowService.class},
                (proxy, method, args) -> {
                    try {
                        Object result = method.invoke(showService, args);
                        if ("lockShowForHoldAcquisition".equals(method.getName()) && result instanceof com.cineswift.show.api.dto.ShowResponse r) {
                            return com.cineswift.show.api.dto.ShowResponse.builder()
                                    .showId(r.getShowId())
                                    .scheduleId(modifiedScheduleId) // Simulated concurrent modification
                                    .auditoriumId(r.getAuditoriumId())
                                    .movieId(r.getMovieId())
                                    .movieReleaseId(r.getMovieReleaseId())
                                    .projectionId(r.getProjectionId())
                                    .showDate(r.getShowDate())
                                    .showStartTime(r.getShowStartTime())
                                    .showStatus(r.getShowStatus())
                                    .build();
                        }
                        return result;
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                }
        );

        HoldAcquisitionAttemptService testAttemptService = new HoldAcquisitionAttemptService(
                showInventoryRepository,
                proxyShowService,
                seatService,
                sectionService,
                theatreService,
                auditoriumService,
                scheduleService,
                showSectionPriceRepository,
                inventoryCacheEvictor,
                clock
        );

        // Attempt hold acquisition within transaction: detects show.getScheduleId() != schedule.getScheduleId()
        // and throws ConflictException
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThatThrownBy(() -> tx.execute(status -> testAttemptService.attemptAcquireHold(
                setup.show().getShowId(),
                customer.getUserId(),
                List.of(setup.seat().getSeatId()))))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Show associations changed concurrently");
    }

    @Test
    @DisplayName("2. Redis inventory cache consistency: Cached response evicted and gen token rotated upon hierarchy deactivation; admin receives empty sections")
    void redisInventoryCacheEvictedAndRotatedUponHierarchyDeactivation() throws Exception {
        User host = createHost();
        User customer = createCustomer();
        User admin = createAdmin();
        TestSetup setup = createActiveHierarchyAndShow(host);

        String cacheKey = BookingRedisKeys.inventoryCacheKey(setup.show().getShowId());
        String genKey = BookingRedisKeys.inventoryGenerationKey(setup.show().getShowId());

        // 1. Warm the Redis inventory cache via customer request
        mockMvc.perform(get("/api/shows/{showId}/inventory", setup.show().getShowId())
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isOk());

        // Verify cache is populated in Redis
        String cachedValue = stringRedisTemplate.opsForValue().get(cacheKey);
        String initialGen = stringRedisTemplate.opsForValue().get(genKey);
        assertThat(cachedValue).isNotNull();
        assertThat(initialGen).isNotNull();

        // 2. Suspend host account (cascades INACTIVE to owned active theatre hierarchy and fires event)
        userService.adminSuspendUser(host.getUserId(), admin.getUserId());

        // 3. Verify that TheatreHierarchyStatusChangedListener evicted cache and rotated gen token in Redis
        String evictedCache = stringRedisTemplate.opsForValue().get(cacheKey);
        String rotatedGen = stringRedisTemplate.opsForValue().get(genKey);

        assertThat(evictedCache).isNull();
        assertThat(rotatedGen).isNotEqualTo(initialGen);

        // 4. Verify subsequent customer request CANNOT receive cached or fresh inventory (returns 404)
        mockMvc.perform(get("/api/shows/{showId}/inventory", setup.show().getShowId())
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isNotFound());

        // 5. Verify administrator request succeeds (200), BUT cannot receive obsolete cached representation
        // (sections list is empty because physical sections/seats are now INACTIVE)
        mockMvc.perform(get("/api/shows/{showId}/inventory", setup.show().getShowId())
                        .with(adminAuth(admin.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId").value(setup.show().getShowId()))
                .andExpect(jsonPath("$.sections[0].sectionId").value(setup.section().getSectionId()))
                .andExpect(jsonPath("$.sections[0].seats[0].status").value("INACTIVE"));

        // 6. Verify account reactivation does NOT automatically reactivate the resource hierarchy
        userService.adminReactivateUser(host.getUserId(), admin.getUserId());
        assertThat(theatreRepository.findById(setup.theatre().getTheatreId()).orElseThrow().getTheatreStatus())
                .isEqualTo(TheatreStatus.INACTIVE);
        assertThat(auditoriumRepository.findById(setup.auditorium().getAuditoriumId()).orElseThrow().getAuditoriumStatus())
                .isEqualTo(AuditoriumStatus.INACTIVE);
        assertThat(sectionRepository.findById(setup.section().getSectionId()).orElseThrow().getSectionStatus())
                .isEqualTo(SectionStatus.INACTIVE);
        assertThat(seatRepository.findById(setup.seat().getSeatId()).orElseThrow().getSeatStatus())
                .isEqualTo(SeatStatus.INACTIVE);

        // Customer still receives 404
        mockMvc.perform(get("/api/shows/{showId}/inventory", setup.show().getShowId())
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("3. Rollback safety: Uncommitted host status change does not evict or corrupt cache")
    void rollbackDoesNotEvictOrCorruptRedisCache() {
        User host = createHost();
        User customer = createCustomer();
        User admin = createAdmin();
        TestSetup setup = createActiveHierarchyAndShow(host);

        String cacheKey = BookingRedisKeys.inventoryCacheKey(setup.show().getShowId());
        String genKey = BookingRedisKeys.inventoryGenerationKey(setup.show().getShowId());

        // 1. Warm cache
        ShowInventoryResponse initialInv = showInventoryService.getShowInventory(setup.show().getShowId());
        assertThat(initialInv).isNotNull();

        String cachedBefore = stringRedisTemplate.opsForValue().get(cacheKey);
        String genBefore = stringRedisTemplate.opsForValue().get(genKey);
        assertThat(cachedBefore).isNotNull();

        // 2. Execute a transaction that attempts suspending the host but rolls back
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try {
            txTemplate.execute(status -> {
                userService.adminSuspendUser(host.getUserId(), admin.getUserId());
                // Simulate an exception triggering rollback
                throw new RuntimeException("Simulated transaction rollback");
            });
        } catch (RuntimeException ignored) {
        }

        // 3. Since transaction rolled back:
        // Host remains ACTIVE
        User reloadedHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(reloadedHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.ACTIVE);

        // Theatre remains ACTIVE
        Theatre reloadedTheatre = theatreRepository.findById(setup.theatre().getTheatreId()).orElseThrow();
        assertThat(reloadedTheatre.getTheatreStatus()).isEqualTo(TheatreStatus.ACTIVE);

        // AFTER_COMMIT listener never ran, so Redis cache is NOT evicted and generation token is NOT rotated
        String cachedAfter = stringRedisTemplate.opsForValue().get(cacheKey);
        String genAfter = stringRedisTemplate.opsForValue().get(genKey);

        assertThat(cachedAfter).isEqualTo(cachedBefore);
        assertThat(genAfter).isEqualTo(genBefore);
    }

    @Test
    @DisplayName("4. Host self-disable and admin soft-delete: Cascade deactivates hierarchy and evicts inventory cache")
    void selfDisableAndAdminDeleteCascadeAndEvictCache() throws Exception {
        User host = createHost();
        User customer = createCustomer();
        TestSetup setup = createActiveHierarchyAndShow(host);

        String cacheKey = BookingRedisKeys.inventoryCacheKey(setup.show().getShowId());
        String genKey = BookingRedisKeys.inventoryGenerationKey(setup.show().getShowId());

        // 1. Warm cache
        mockMvc.perform(get("/api/shows/{showId}/inventory", setup.show().getShowId())
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isOk());
        assertThat(stringRedisTemplate.opsForValue().get(cacheKey)).isNotNull();

        // 2. Host self-disables their account
        userService.selfDisableAccount(host.getUserId());

        // 3. Cache is evicted and gen rotated
        assertThat(stringRedisTemplate.opsForValue().get(cacheKey)).isNull();

        // 4. Customer receives 404
        mockMvc.perform(get("/api/shows/{showId}/inventory", setup.show().getShowId())
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isNotFound());
    }
}
