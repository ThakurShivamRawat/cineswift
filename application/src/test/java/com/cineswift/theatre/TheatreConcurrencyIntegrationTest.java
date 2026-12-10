package com.cineswift.theatre;

import com.cineswift.booking.api.dto.hold.HoldResponse;
import com.cineswift.booking.api.service.HoldService;
import com.cineswift.common.exception.ConflictException;
import com.cineswift.common.exception.ResourceNotFoundException;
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
import com.cineswift.show.api.dto.ShowResponse;
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.api.spi.ShowInventoryProvisioner;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.theatre.api.dto.CreateAuditoriumRequest;
import com.cineswift.theatre.api.dto.AuditoriumResponse;
import com.cineswift.theatre.api.service.AuditoriumService;
import com.cineswift.theatre.api.dto.CreateTheatreRequest;
import com.cineswift.theatre.api.dto.TheatreManagementResponse;
import com.cineswift.theatre.api.dto.UpdateTheatreRequest;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.SeatStatus;
import com.cineswift.theatre.api.model.SectionStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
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
import com.cineswift.user.api.service.UserService;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class TheatreConcurrencyIntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private TheatreService theatreService;

    @Autowired
    private AuditoriumService auditoriumService;

    @Autowired
    private ShowService showService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private ShowInventoryProvisioner showInventoryProvisioner;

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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private TestFixtureRegistry registry;

    @BeforeEach
    void setUp() {
        this.registry = registryProvider.getIfAvailable();
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private User createHost() {
        User user = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1989, 2, 14))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@conc.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private User createAdmin() {
        User user = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1980, 1, 1))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@conc.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private User createCustomer() {
        User user = userRepository.save(User.builder()
                .userFullName("Customer " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1994, 9, 18))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@conc.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerUser(user.getUserId());
        }
        return user;
    }

    private record MovieFixture(Movie movie, MovieRelease movieRelease, Projection projection) {}

    private MovieFixture createMovieFixture(Schedule schedule) {
        String uid = UUID.randomUUID().toString().substring(0, 8);
        Language language = languageRepository.save(Language.builder()
                .languageName("Lang " + uid)
                .build());

        Certificate certificate = certificateRepository.save(Certificate.builder()
                .certificateSymbol("U " + uid)
                .certificateDescription("Universal")
                .build());

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie " + uid)
                .movieDescription("Desc " + uid)
                .build());

        Projection projection = projectionRepository.save(Projection.builder()
                .projectionName("Proj " + uid)
                .build());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), projection.getProjectionId()))
                .movie(movie)
                .projection(projection)
                .build());

        MovieRelease movieRelease = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(language)
                .certificate(certificate)
                .movieDuration(120)
                .releaseDate(LocalDate.now(clock).minusDays(10))
                .build());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());

        if (registry != null) {
            registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId());
            registry.registerMovieRelease(movie.getMovieId(), movieRelease.getId().getMovieReleaseId());
            registry.registerMovieProjection(movie.getMovieId(), projection.getProjectionId());
            registry.registerMovie(movie.getMovieId());
            registry.registerProjection(projection.getProjectionId());
            registry.registerCertificate(certificate.getCertificateId());
            registry.registerLanguage(language.getLanguageId());
        }

        return new MovieFixture(movie, movieRelease, projection);
    }

    @Test
    @DisplayName("1. Concurrent createTheatre vs Host Deactivation: No active theatre can be owned by inactive host")
    void concurrentCreateTheatreVsHostDeactivation() throws Exception {
        User host = createHost();
        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> createError = new AtomicReference<>();
        AtomicReference<Throwable> deactivateError = new AtomicReference<>();
        AtomicReference<TheatreManagementResponse> createdResponse = new AtomicReference<>();

        CreateTheatreRequest request = new CreateTheatreRequest(
                "Concurrent Cinema " + UUID.randomUUID().toString().substring(0, 6),
                12.9716,
                77.5946,
                "Karnataka",
                "100 Feet Rd",
                "Indiranagar",
                "560038",
                "Bangalore",
                null
        );

        try {
            Future<?> f1 = executor.submit(() -> {
                try {
                    startLatch.await();
                    TheatreManagementResponse res = theatreService.createTheatre(request, host.getUserId(), false);
                    createdResponse.set(res);
                    if (registry != null && res != null) {
                        registry.registerTheatre(res.getTheatreId());
                    }
                } catch (Throwable t) {
                    createError.set(t);
                }
            });

            Future<?> f2 = executor.submit(() -> {
                try {
                    startLatch.await();
                    userService.selfDisableAccount(host.getUserId());
                } catch (Throwable t) {
                    deactivateError.set(t);
                }
            });

            startLatch.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdown();
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(5, TimeUnit.SECONDS);
            }
        }

        // Host account is DISABLED
        User finalHost = userRepository.findById(host.getUserId()).orElseThrow();
        assertThat(finalHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);

        // Core invariant: If creation succeeded before deactivation, deactivation must have cascaded to INACTIVE.
        // If deactivation ran first, creation must have failed.
        // Under NO interleaving can any theatre owned by this host be ACTIVE.
        List<Theatre> hostTheatres = theatreRepository.findByOwnerUserId(host.getUserId());
        for (Theatre th : hostTheatres) {
            assertThat(th.getTheatreStatus())
                    .withFailMessage("Invariant violated: Active theatre owned by disabled host!")
                    .isEqualTo(TheatreStatus.INACTIVE);
        }
    }

    @Test
    @DisplayName("2. Concurrent attemptAcquireHold vs Theatre Deactivation: Hold cannot commit against inactive hierarchy")
    void concurrentHoldAcquisitionVsTheatreDeactivation() throws Exception {
        User host = createHost();
        User customer = createCustomer();

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Hold Conc Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.97)
                .theatreLongitude(77.59)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Koramangala")
                .addressLine("100 Feet Rd")
                .pincode("560034")
                .ownerUserId(host.getUserId())
                .build());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(5)
                .columns(5)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        Section sec = sectionRepository.save(Section.builder()
                .auditorium(aud)
                .sectionName("Standard")
                .sectionStatus(SectionStatus.ACTIVE)
                .build());

        Seat seat = seatRepository.save(Seat.builder()
                .section(sec)
                .rowName("A")
                .seatPosition(1)
                .gridRow(0)
                .gridCol(0)
                .seatStatus(SeatStatus.ACTIVE)
                .build());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());

        MovieFixture mf = createMovieFixture(sched);

        Show show = showRepository.save(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        showInventoryProvisioner.provisionInventoryForShow(show.getShowId(), aud.getAuditoriumId());

        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
            registry.registerAuditorium(aud.getAuditoriumId());
            registry.registerSection(sec.getSectionId());
            registry.registerSeat(seat.getSeatId());
            registry.registerSchedule(sched.getScheduleId());
            registry.registerShow(show.getShowId());
            registry.registerRedisKey(com.cineswift.booking.internal.redis.BookingRedisKeys.inventoryCacheKey(show.getShowId()));
            registry.registerRedisKey(com.cineswift.booking.internal.redis.BookingRedisKeys.inventoryGenerationKey(show.getShowId()));
        }

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> holdError = new AtomicReference<>();
        AtomicReference<Throwable> deactError = new AtomicReference<>();

        try {
            Future<?> f1 = executor.submit(() -> {
                try {
                    startLatch.await();
                    holdService.acquireHold(show.getShowId(), customer.getUserId(), List.of(seat.getSeatId()));
                } catch (Throwable t) {
                    holdError.set(t);
                }
            });

            Future<?> f2 = executor.submit(() -> {
                try {
                    startLatch.await();
                    theatreService.deactivateTheatre(theatre.getTheatreId(), host.getUserId(), false);
                } catch (Throwable t) {
                    deactError.set(t);
                }
            });

            startLatch.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdown();
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(5, TimeUnit.SECONDS);
            }
        }

        // Either deactivation failed because a SCHEDULED show exists (guard blocked it),
        // OR deactivation succeeded and hold failed because theatre became INACTIVE.
        // Both cannot succeed against inconsistent state!
        Theatre finalTheatre = theatreRepository.findById(theatre.getTheatreId()).orElseThrow();
        if (finalTheatre.getTheatreStatus() == TheatreStatus.INACTIVE) {
            assertThat(holdError.get())
                    .withFailMessage("Hold must have failed if theatre was deactivated!")
                    .isNotNull();
        } else {
            // Theatre is ACTIVE: deactivation was rejected by guard
            assertThat(deactError.get()).isInstanceOf(ConflictException.class);
        }
    }

    @Test
    @DisplayName("3. Concurrent Admin Ownership Transfer vs Host Deactivation: Ascending ID lock prevents deadlocks")
    void concurrentOwnershipTransferVsHostDeactivation() throws Exception {
        User hostA = createHost();
        User hostB = createHost();
        User admin = createAdmin();

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Transfer Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.97)
                .theatreLongitude(77.59)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(hostA.getUserId())
                .build());
        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
        }

        UpdateTheatreRequest transferReq = new UpdateTheatreRequest(
                theatre.getTheatreName(),
                theatre.getTheatreLatitude(),
                theatre.getTheatreLongitude(),
                theatre.getState(),
                theatre.getAddressLine(),
                theatre.getLocality(),
                theatre.getPincode(),
                theatre.getCity(),
                theatre.getTheatreStatus(),
                hostB.getUserId()
        );

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> transferError = new AtomicReference<>();
        AtomicReference<Throwable> deactError = new AtomicReference<>();

        try {
            Future<?> f1 = executor.submit(() -> {
                try {
                    startLatch.await();
                    theatreService.updateTheatre(theatre.getTheatreId(), transferReq, admin.getUserId(), true);
                } catch (Throwable t) {
                    transferError.set(t);
                }
            });

            Future<?> f2 = executor.submit(() -> {
                try {
                    startLatch.await();
                    userService.selfDisableAccount(hostB.getUserId());
                } catch (Throwable t) {
                    deactError.set(t);
                }
            });

            startLatch.countDown();
            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdown();
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(5, TimeUnit.SECONDS);
            }
        }

        // Proves deterministic execution with zero deadlocks:
        // Either transfer completed before deactivation (then deactivation of hostB cascades INACTIVE to theatre),
        // or deactivation of hostB occurred first (then transfer is rejected because hostB is not active).
        Theatre finalTheatre = theatreRepository.findById(theatre.getTheatreId()).orElseThrow();
        User finalHostB = userRepository.findById(hostB.getUserId()).orElseThrow();
        assertThat(finalHostB.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);

        if (finalTheatre.getOwnerUserId().equals(hostB.getUserId())) {
            // Transferred to host B, who is disabled -> theatre MUST be INACTIVE
            assertThat(finalTheatre.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);
        } else {
            // Retained host A
            assertThat(finalTheatre.getOwnerUserId()).isEqualTo(hostA.getUserId());
        }
    }

    @Test
    @DisplayName("4. Concurrent Show Updates: Sorted multi-resource locking protocol executes safely")
    void concurrentShowUpdatesExecuteSafely() throws Exception {
        User host = createHost();
        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Show Update Cinema " + UUID.randomUUID().toString().substring(0, 6))
                .theatreLatitude(12.97)
                .theatreLongitude(77.59)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(host.getUserId())
                .build());

        Auditorium aud = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Screen 1")
                .rows(5)
                .columns(5)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        Schedule sched = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());

        MovieFixture mf = createMovieFixture(sched);

        Show show = showRepository.save(Show.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        if (registry != null) {
            registry.registerTheatre(theatre.getTheatreId());
            registry.registerAuditorium(aud.getAuditoriumId());
            registry.registerSchedule(sched.getScheduleId());
            registry.registerShow(show.getShowId());
            registry.registerShowInventoryCache(show.getShowId());
        }

        UpdateShowRequest updateReq1 = UpdateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(3))
                .showStartTime(LocalTime.of(19, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        UpdateShowRequest updateReq2 = UpdateShowRequest.builder()
                .scheduleId(sched.getScheduleId())
                .movieId(mf.movie().getMovieId())
                .movieReleaseId(mf.movieRelease().getId().getMovieReleaseId())
                .auditoriumId(aud.getAuditoriumId())
                .projectionId(mf.projection().getProjectionId())
                .showDate(LocalDate.now(clock).plusDays(4))
                .showStartTime(LocalTime.of(20, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        try {
            Future<ShowResponse> f1 = executor.submit(() -> {
                startLatch.await();
                return showService.updateShow(show.getShowId(), updateReq1, host.getUserId(), false);
            });

            Future<ShowResponse> f2 = executor.submit(() -> {
                startLatch.await();
                return showService.updateShow(show.getShowId(), updateReq2, host.getUserId(), false);
            });

            startLatch.countDown();
            ShowResponse r1 = f1.get(10, TimeUnit.SECONDS);
            ShowResponse r2 = f2.get(10, TimeUnit.SECONDS);

            assertThat(r1).isNotNull();
            assertThat(r2).isNotNull();
        } finally {
            executor.shutdown();
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(5, TimeUnit.SECONDS);
            }
        }

        Show finalShow = showRepository.findById(show.getShowId()).orElseThrow();
        assertThat(finalShow.getShowDate()).isIn(LocalDate.now(clock).plusDays(3), LocalDate.now(clock).plusDays(4));
    }

    @Test
    @DisplayName("5. Concurrent createAuditorium vs Host Deactivation: Lock order User -> Theatre serializes operations and leaves NO active auditorium under inactive host")
    void concurrentCreateAuditoriumVsHostDeactivation() throws Exception {
        for (int i = 0; i < 3; i++) {
            User host = createHost();
            Theatre theatre = theatreRepository.save(Theatre.builder()
                    .theatreName("Conc Theatre " + UUID.randomUUID().toString().substring(0, 6))
                    .theatreLatitude(12.9)
                    .theatreLongitude(77.6)
                    .theatreStatus(TheatreStatus.ACTIVE)
                    .state("Karnataka")
                    .city("Bangalore")
                    .locality("Indiranagar")
                    .addressLine("100 Feet Rd")
                    .pincode("560038")
                    .ownerUserId(host.getUserId())
                    .build());
            if (registry != null) {
                registry.registerTheatre(theatre.getTheatreId());
            }

            ExecutorService executor = Executors.newFixedThreadPool(2);
            CountDownLatch startLatch = new CountDownLatch(1);

            AtomicReference<AuditoriumResponse> auditoriumCreated = new AtomicReference<>();
            AtomicReference<Throwable> createError = new AtomicReference<>();
            AtomicReference<Throwable> deactivateError = new AtomicReference<>();

            String audiName = "Race Screen " + UUID.randomUUID().toString().substring(0, 6);
            CreateAuditoriumRequest createReq = new CreateAuditoriumRequest(audiName, 10, 10);

            try {
                Future<?> f1 = executor.submit(() -> {
                    try {
                        startLatch.await();
                        AuditoriumResponse res = auditoriumService.createAuditorium(theatre.getTheatreId(), createReq, host.getUserId(), false);
                        auditoriumCreated.set(res);
                        if (registry != null && res != null) {
                            registry.registerAuditorium(res.getAuditoriumId());
                        }
                    } catch (Throwable t) {
                        createError.set(t);
                    }
                });

                Future<?> f2 = executor.submit(() -> {
                    try {
                        startLatch.await();
                        userService.selfDisableAccount(host.getUserId());
                    } catch (Throwable t) {
                        deactivateError.set(t);
                    }
                });

                startLatch.countDown();
                f1.get(10, TimeUnit.SECONDS);
                f2.get(10, TimeUnit.SECONDS);
            } finally {
                executor.shutdown();
                if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                    executor.shutdownNow();
                    executor.awaitTermination(5, TimeUnit.SECONDS);
                }
            }

            assertThat(deactivateError.get()).isNull();

            User updatedHost = userRepository.findById(host.getUserId()).orElseThrow();
            assertThat(updatedHost.getUserAccountStatus()).isEqualTo(UserAccountStatus.DISABLED);

            Theatre updatedTheatre = theatreRepository.findById(theatre.getTheatreId()).orElseThrow();
            assertThat(updatedTheatre.getTheatreStatus()).isEqualTo(TheatreStatus.INACTIVE);

            List<Auditorium> auditoriums = auditoriumRepository.findByTheatreTheatreId(theatre.getTheatreId());
            for (Auditorium aud : auditoriums) {
                assertThat(aud.getAuditoriumStatus())
                        .as("No active auditorium can exist under an inactive theatre or disabled host")
                        .isEqualTo(AuditoriumStatus.INACTIVE);
            }

            if (auditoriumCreated.get() == null) {
                assertThat(createError.get())
                        .as("If creation failed, it must be due to ConflictException on inactive parent")
                        .isInstanceOf(ConflictException.class);
            }
        }
    }
}
