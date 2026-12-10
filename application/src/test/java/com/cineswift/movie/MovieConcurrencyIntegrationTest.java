package com.cineswift.movie;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.dto.CreateMovieReleaseRequest;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.Projection;
import com.cineswift.movie.internal.repository.CertificateRepository;
import com.cineswift.movie.internal.repository.GenreRepository;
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
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.theatre.api.model.AuditoriumStatus;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.internal.model.Auditorium;
import com.cineswift.theatre.internal.model.Theatre;
import com.cineswift.theatre.internal.repository.AuditoriumRepository;
import com.cineswift.theatre.internal.repository.TheatreRepository;
import com.cineswift.user.api.model.UserAccountStatus;
import com.cineswift.user.api.model.UserRole;
import com.cineswift.user.internal.model.User;
import com.cineswift.user.internal.repository.UserRepository;
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class MovieConcurrencyIntegrationTest {

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private MovieService movieService;

    @Autowired
    private MovieReleaseService movieReleaseService;

    @Autowired
    private GenreRepository genreRepository;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

    @Autowired
    private ProjectionRepository projectionRepository;

    @Autowired
    private MovieProjectionRepository movieProjectionRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private AuditoriumRepository auditoriumRepository;

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Autowired
    private ScheduleMovieReleaseRepository scheduleMovieReleaseRepository;

    @Autowired
    private ShowRepository showRepository;

    @Autowired
    private ShowService showService;

    @Autowired
    private java.time.Clock clock;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User adminUser;
    private Language testLanguage;
    private Certificate testCertificate;
    private Genre testGenre;
    private Projection testProjection;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@concurflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        String suffix = UUID.randomUUID().toString().substring(0, 6);
        testGenre = genreRepository.save(Genre.builder().genreName("Genre " + suffix).build());
        registry.registerGenre(testGenre.getGenreId());

        testLanguage = languageRepository.save(Language.builder().languageName("Lang " + suffix).build());
        registry.registerLanguage(testLanguage.getLanguageId());

        testCertificate = certificateRepository.save(Certificate.builder().certificateSymbol("U" + suffix).build());
        registry.registerCertificate(testCertificate.getCertificateId());

        testProjection = projectionRepository.save(Projection.builder().projectionName("IMAX " + suffix).build());
        registry.registerProjection(testProjection.getProjectionId());
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    private Movie createActiveMovie(String title) {
        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle(title)
                .movieDescription("Concur test movie")
                .movieStatus(MovieStatus.ACTIVE)
                .genres(Set.of(testGenre))
                .build());
        if (registry != null) {
            registry.registerMovie(movie.getMovieId());
        }
        return movie;
    }

    @Test
    @DisplayName("Concurrency: If Release creation commits first, subsequent Movie deactivation cascades over it")
    void releaseCreationCommitsFirstThenDeactivationCascades() throws Exception {
        Movie movie = createActiveMovie("Cascade Race 1 " + UUID.randomUUID());

        // 1. Release creation commits first
        CreateMovieReleaseRequest request = new CreateMovieReleaseRequest(
                testLanguage.getLanguageId(),
                testCertificate.getCertificateId(),
                135,
                LocalDate.now(clock).plusDays(10)
        );
        var releaseRes = movieReleaseService.createMovieRelease(movie.getMovieId(), request);
        registry.registerMovieRelease(movie.getMovieId(), releaseRes.getMovieReleaseId());

        // 2. Movie deactivation executes after
        movieService.deactivateMovie(movie.getMovieId());

        // Verify movie is INACTIVE and newly created release is also INACTIVE
        Movie refreshed = movieRepository.findById(movie.getMovieId()).orElseThrow();
        assertThat(refreshed.getMovieStatus()).isEqualTo(MovieStatus.INACTIVE);

        List<MovieRelease> releases = movieReleaseRepository.findByIdMovieId(movie.getMovieId());
        assertThat(releases).isNotEmpty();
        for (MovieRelease rel : releases) {
            assertThat(rel.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);
        }
    }

    @Test
    @DisplayName("Concurrency: If Movie deactivation commits first, subsequent Release creation detects inactive parent and fails")
    void movieDeactivationCommitsFirstThenReleaseCreationRejected() {
        Movie movie = createActiveMovie("Cascade Race 2 " + UUID.randomUUID());

        // 1. Movie deactivation commits first
        movieService.deactivateMovie(movie.getMovieId());

        Movie refreshed = movieRepository.findById(movie.getMovieId()).orElseThrow();
        assertThat(refreshed.getMovieStatus()).isEqualTo(MovieStatus.INACTIVE);

        // 2. Attempting to create release under inactive parent movie must fail
        CreateMovieReleaseRequest request = new CreateMovieReleaseRequest(
                testLanguage.getLanguageId(),
                testCertificate.getCertificateId(),
                135,
                LocalDate.now(clock).plusDays(10)
        );

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                movieReleaseService.createMovieRelease(movie.getMovieId(), request)
        ).isInstanceOf(ConflictException.class)
                .hasMessageContaining("is INACTIVE");

        // Verify no releases were created
        List<MovieRelease> releases = movieReleaseRepository.findByIdMovieId(movie.getMovieId());
        assertThat(releases).isEmpty();
    }

    @Test
    @DisplayName("Concurrency: Concurrent Movie deactivation and Release creation serialize via pessimistic lock")
    void concurrentDeactivationAndReleaseCreationSerializeSafely() throws Exception {
        Movie movie = createActiveMovie("Pessimistic Race " + UUID.randomUUID());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> createError = new AtomicReference<>();
        AtomicReference<Throwable> deactError = new AtomicReference<>();

        try {
            Future<?> f1 = executor.submit(() -> {
                try {
                    startLatch.await();
                    CreateMovieReleaseRequest request = new CreateMovieReleaseRequest(
                            testLanguage.getLanguageId(),
                            testCertificate.getCertificateId(),
                            140,
                            LocalDate.now(clock).plusDays(14)
                    );
                    var releaseRes = movieReleaseService.createMovieRelease(movie.getMovieId(), request);
                    if (registry != null && releaseRes != null) {
                        registry.registerMovieRelease(movie.getMovieId(), releaseRes.getMovieReleaseId());
                    }
                } catch (Throwable t) {
                    createError.set(t);
                }
            });

            Future<?> f2 = executor.submit(() -> {
                try {
                    startLatch.await();
                    movieService.deactivateMovie(movie.getMovieId());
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

        Movie refreshedMovie = movieRepository.findById(movie.getMovieId()).orElseThrow();
        List<MovieRelease> releases = movieReleaseRepository.findByIdMovieId(movie.getMovieId());

        if (createError.get() == null && deactError.get() == null) {
            // Case A: Release creation committed first, then deactivation cascaded over it
            assertThat(refreshedMovie.getMovieStatus()).isEqualTo(MovieStatus.INACTIVE);
            assertThat(releases).isNotEmpty();
            for (MovieRelease rel : releases) {
                assertThat(rel.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);
            }
        } else if (createError.get() != null) {
            // Case B: Movie deactivation committed first, Release creation observed inactive parent and failed
            assertThat(createError.get()).isInstanceOf(ConflictException.class);
            assertThat(refreshedMovie.getMovieStatus()).isEqualTo(MovieStatus.INACTIVE);
            assertThat(releases).isEmpty();
        } else {
            // If deactivation failed, release was created
            assertThat(refreshedMovie.getMovieStatus()).isEqualTo(MovieStatus.ACTIVE);
            assertThat(releases).isNotEmpty();
        }
    }

    @Test
    @DisplayName("Concurrency: Concurrent Show creation and Movie deactivation maintain consistent state with zero deadlocks")
    void concurrentShowCreationAndMovieDeactivation() throws Exception {
        Movie movie = createActiveMovie("Show Deact Race " + UUID.randomUUID());

        CreateMovieReleaseRequest relRequest = new CreateMovieReleaseRequest(
                testLanguage.getLanguageId(),
                testCertificate.getCertificateId(),
                120,
                LocalDate.now(clock).plusDays(7)
        );
        var releaseRes = movieReleaseService.createMovieRelease(movie.getMovieId(), relRequest);

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), testProjection.getProjectionId()))
                .movie(movie)
                .projection(testProjection)
                .build());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Race Cinema " + UUID.randomUUID())
                .theatreLatitude(12.92)
                .theatreLongitude(77.62)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("HSR")
                .addressLine("27th Main")
                .pincode("560102")
                .ownerUserId(adminUser.getUserId())
                .build());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());

        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(5))
                .bookingStartDate(LocalDate.now(clock).plusDays(1))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), releaseRes.getMovieReleaseId()))
                .schedule(schedule)
                .build());

        registry.registerMovieProjection(movie.getMovieId(), testProjection.getProjectionId());
        registry.registerMovieRelease(movie.getMovieId(), releaseRes.getMovieReleaseId());
        registry.registerTheatre(theatre.getTheatreId());
        registry.registerAuditorium(auditorium.getAuditoriumId());
        registry.registerSchedule(schedule.getScheduleId());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), releaseRes.getMovieReleaseId());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> showCreateError = new AtomicReference<>();
        AtomicReference<Throwable> deactError = new AtomicReference<>();

        try {
            Future<?> f1 = executor.submit(() -> {
                try {
                    startLatch.await();
                    CreateShowRequest showReq = new CreateShowRequest(
                            schedule.getScheduleId(),
                            movie.getMovieId(),
                            releaseRes.getMovieReleaseId(),
                            auditorium.getAuditoriumId(),
                            testProjection.getProjectionId(),
                            LocalDate.now(clock).plusDays(2),
                            LocalTime.of(16, 0)
                    );
                    var showRes = showService.createShow(showReq, adminUser.getUserId(), true);
                    if (registry != null && showRes != null) {
                        registry.registerShow(showRes.getShowId());
                        registry.registerShowInventoryCache(showRes.getShowId());
                    }
                } catch (Throwable t) {
                    showCreateError.set(t);
                }
            });

            Future<?> f2 = executor.submit(() -> {
                try {
                    startLatch.await();
                    movieService.deactivateMovie(movie.getMovieId());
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

        showRepository.findByScheduleId(schedule.getScheduleId()).forEach(s -> {
            registry.registerShow(s.getShowId());
            registry.registerShowInventoryCache(s.getShowId());
        });

        // Exactly one should succeed, or if both succeed sequentially:
        // An active SCHEDULED show must NEVER exist under an INACTIVE movie.
        Movie refreshedMovie = movieRepository.findById(movie.getMovieId()).orElseThrow();
        boolean hasScheduledShows = showRepository.existsByMovieIdAndShowStatus(movie.getMovieId(), ShowStatus.SCHEDULED);

        if (hasScheduledShows) {
            // If show was created, movie must NOT have been deactivated
            assertThat(refreshedMovie.getMovieStatus()).isEqualTo(MovieStatus.ACTIVE);
            assertThat(deactError.get()).isNotNull();
        } else if (refreshedMovie.getMovieStatus() == MovieStatus.INACTIVE) {
            // If movie was deactivated, show must NOT have been created
            assertThat(showCreateError.get()).isNotNull();
        }
    }
}
