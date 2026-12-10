package com.cineswift.movie;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.dto.AddProjectionToMovieRequest;
import com.cineswift.movie.api.dto.CreateMovieReleaseRequest;
import com.cineswift.movie.api.model.CertificateStatus;
import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.model.ProjectionStatus;
import com.cineswift.movie.api.service.MovieProjectionService;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.service.ProjectionService;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.MovieRelease;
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
import com.cineswift.show.api.dto.CreateShowRequest;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.api.service.ShowService;
import com.cineswift.show.internal.model.Show;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.cineswift.test.util.TestFixtureRegistry;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ProjectionConcurrencyIntegrationTest {

    @Autowired
    private ProjectionRepository projectionRepository;

    @Autowired
    private ProjectionService projectionService;

    @Autowired
    private MovieProjectionRepository movieProjectionRepository;

    @Autowired
    private MovieProjectionService movieProjectionService;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

    @Autowired
    private MovieReleaseService movieReleaseService;

    @Autowired
    private LanguageRepository languageRepository;

    @Autowired
    private CertificateRepository certificateRepository;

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
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User adminUser;
    private Language testLanguage;
    private Certificate testCertificate;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@projconc.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        testLanguage = languageRepository.save(Language.builder()
                .languageName("Lang_" + UUID.randomUUID().toString().substring(0, 6))
                .languageStatus(LanguageStatus.ACTIVE)
                .build());
        registry.registerLanguage(testLanguage.getLanguageId());

        testCertificate = certificateRepository.save(Certificate.builder()
                .certificateSymbol("C_" + UUID.randomUUID().toString().substring(0, 5))
                .certificateStatus(CertificateStatus.ACTIVE)
                .build());
        registry.registerCertificate(testCertificate.getCertificateId());
    }

    @AfterEach
    void tearDown() {
        registry.cleanUp();
    }

    @Test
    @DisplayName("Concurrency: Concurrent MovieProjection association and Projection deactivation serialize safely")
    void concurrentMovieProjectionAssociationAndDeactivationSerialize() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Projection projection = projectionRepository.save(Projection.builder()
                .projectionName("CONC_PROJ_" + tag)
                .projectionStatus(ProjectionStatus.ACTIVE)
                .build());
        registry.registerProjection(projection.getProjectionId());

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Conc Movie " + tag)
                .movieStatus(MovieStatus.ACTIVE)
                .build());
        registry.registerMovie(movie.getMovieId());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<Throwable> addError = new AtomicReference<>();
        AtomicReference<Throwable> deactError = new AtomicReference<>();

        try {
            Future<?> f1 = executor.submit(() -> {
                try {
                    startLatch.await();
                    movieProjectionService.addProjectionToMovie(movie.getMovieId(),
                            new AddProjectionToMovieRequest(projection.getProjectionId()));
                    registry.registerMovieProjection(movie.getMovieId(), projection.getProjectionId());
                } catch (Throwable t) {
                    addError.set(t);
                }
            });

            Future<?> f2 = executor.submit(() -> {
                try {
                    startLatch.await();
                    projectionService.deactivateProjection(projection.getProjectionId());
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

        Projection refreshed = projectionRepository.findById(projection.getProjectionId()).orElseThrow();
        boolean associationExists = movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(movie.getMovieId(), projection.getProjectionId());

        if (addError.get() == null && deactError.get() == null) {
            // Association acquired lock first, succeeded, then deactivation succeeded.
            // Existing associations are retained when projection is deactivated.
            assertThat(refreshed.getProjectionStatus()).isEqualTo(ProjectionStatus.INACTIVE);
            assertThat(associationExists).isTrue();
        } else if (addError.get() != null) {
            // Deactivation acquired lock first and committed INACTIVE, so association attempt observed INACTIVE and failed with ConflictException.
            assertThat(addError.get()).isInstanceOf(ConflictException.class);
            assertThat(refreshed.getProjectionStatus()).isEqualTo(ProjectionStatus.INACTIVE);
            assertThat(associationExists).isFalse();
        } else {
            // Deactivation failed, association succeeded
            assertThat(refreshed.getProjectionStatus()).isEqualTo(ProjectionStatus.ACTIVE);
            assertThat(associationExists).isTrue();
        }
    }

    @Test
    @DisplayName("Concurrency: Concurrent Show creation and Projection deactivation maintain consistency with zero deadlocks")
    void concurrentShowCreationAndProjectionDeactivation() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Projection projection = projectionRepository.save(Projection.builder()
                .projectionName("SHOW_PROJ_" + tag)
                .projectionStatus(ProjectionStatus.ACTIVE)
                .build());
        registry.registerProjection(projection.getProjectionId());

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Show Conc Movie " + tag)
                .movieStatus(MovieStatus.ACTIVE)
                .build());
        registry.registerMovie(movie.getMovieId());

        var releaseRes = movieReleaseService.createMovieRelease(movie.getMovieId(), new CreateMovieReleaseRequest(
                testLanguage.getLanguageId(),
                testCertificate.getCertificateId(),
                120,
                LocalDate.now(clock).plusDays(5)
        ));

        MovieProjection mp = movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), projection.getProjectionId()))
                .movie(movie)
                .projection(projection)
                .build());
        registry.registerMovieProjection(mp.getId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Conc Cinema " + tag)
                .theatreLatitude(12.92)
                .theatreLongitude(77.62)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("Koramangala")
                .addressLine("80ft Road")
                .pincode("560034")
                .ownerUserId(adminUser.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi 1")
                .rows(10)
                .columns(10)
                .auditoriumStatus(AuditoriumStatus.ACTIVE)
                .build());
        registry.registerAuditorium(auditorium.getAuditoriumId());

        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(LocalDate.now(clock).plusDays(1))
                .toDate(LocalDate.now(clock).plusDays(7))
                .bookingStartDate(LocalDate.now(clock).plusDays(1))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(schedule.getScheduleId());

        ScheduleMovieRelease smr = scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), releaseRes.getMovieReleaseId()))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(smr.getId());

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
                            projection.getProjectionId(),
                            LocalDate.now(clock).plusDays(3),
                            LocalTime.of(15, 30)
                    );
                    var showRes = showService.createShow(showReq, adminUser.getUserId(), true);
                    registry.registerShow(showRes.getShowId());
                    registry.registerShowInventoryCache(showRes.getShowId());
                } catch (Throwable t) {
                    showCreateError.set(t);
                }
            });

            Future<?> f2 = executor.submit(() -> {
                try {
                    startLatch.await();
                    projectionService.deactivateProjection(projection.getProjectionId());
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

        Projection refreshed = projectionRepository.findById(projection.getProjectionId()).orElseThrow();
        boolean hasScheduledShow = showRepository.existsByProjectionIdAndShowStatus(projection.getProjectionId(), ShowStatus.SCHEDULED);

        if (showCreateError.get() == null) {
            // Show creation won the lock. It created a SCHEDULED show.
            // When deactivation ran, the guard detected the SCHEDULED show and rejected deactivation!
            assertThat(deactError.get()).isInstanceOf(ConflictException.class);
            assertThat(refreshed.getProjectionStatus()).isEqualTo(ProjectionStatus.ACTIVE);
            assertThat(hasScheduledShow).isTrue();
        } else {
            // Deactivation won the lock. It set status to INACTIVE.
            // When show creation ran, validateShowConfiguration detected INACTIVE projection and rejected show creation!
            assertThat(showCreateError.get()).isInstanceOf(ConflictException.class);
            assertThat(refreshed.getProjectionStatus()).isEqualTo(ProjectionStatus.INACTIVE);
            assertThat(hasScheduledShow).isFalse();
        }
    }
}
