package com.cineswift.show;

import com.cineswift.movie.api.exception.MovieDependencyConflictException;
import com.cineswift.movie.api.exception.MovieReleaseDependencyConflictException;
import com.cineswift.movie.api.exception.ProjectionDependencyConflictException;
import com.cineswift.movie.api.service.MovieProjectionService;
import com.cineswift.movie.api.service.MovieReleaseService;
import com.cineswift.movie.api.service.MovieService;
import com.cineswift.movie.api.service.ProjectionService;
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
import com.cineswift.schedule.api.exception.ScheduleDependencyConflictException;
import com.cineswift.schedule.api.model.ScheduleStatus;
import com.cineswift.schedule.api.service.ScheduleService;
import com.cineswift.schedule.internal.model.Schedule;
import com.cineswift.schedule.internal.model.ScheduleMovieRelease;
import com.cineswift.schedule.internal.model.ScheduleMovieReleaseId;
import com.cineswift.schedule.internal.repository.ScheduleMovieReleaseRepository;
import com.cineswift.schedule.internal.repository.ScheduleRepository;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.theatre.api.exception.AuditoriumDependencyConflictException;
import com.cineswift.theatre.api.model.TheatreStatus;
import com.cineswift.theatre.api.service.AuditoriumService;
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

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ShowDependencyRollbackIntegrationTest {

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private MovieService movieService;

    @Autowired
    private MovieReleaseService movieReleaseService;

    @Autowired
    private MovieProjectionService movieProjectionService;

    @Autowired
    private ProjectionService projectionService;

    @Autowired
    private AuditoriumService auditoriumService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TheatreRepository theatreRepository;

    @Autowired
    private AuditoriumRepository auditoriumRepository;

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
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User hostUser;
    private Theatre theatre;
    private Auditorium auditorium;
    private Movie movie;
    private Projection projection;
    private MovieRelease movieRelease;
    private Schedule schedule;
    private ScheduleMovieRelease scheduleMovieRelease;
    private Show show;

    @BeforeEach
    void setupTestData() {
        registry = registryProvider.getObject();

        String uid = UUID.randomUUID().toString().substring(0, 8);

        hostUser = userRepository.save(User.builder()
                .userFullName("Rollback Host")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail("rb_host_" + uid + "@example.com")
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(hostUser.getUserId());

        theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Rollback Cinema " + uid)
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Indiranagar")
                .addressLine("100 Feet Rd")
                .pincode("560038")
                .ownerUserId(hostUser.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi RB " + uid)
                .rows(10)
                .columns(12)
                .build());
        registry.registerAuditorium(auditorium.getAuditoriumId());

        Language language = languageRepository.save(Language.builder()
                .languageName("Lang RB " + uid)
                .build());
        registry.registerLanguage(language.getLanguageId());

        Certificate certificate = certificateRepository.save(Certificate.builder()
                .certificateSymbol("U " + uid)
                .certificateDescription("Universal")
                .build());
        registry.registerCertificate(certificate.getCertificateId());

        movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie RB " + uid)
                .movieDescription("Description")
                .build());
        registry.registerMovie(movie.getMovieId());

        projection = projectionRepository.save(Projection.builder()
                .projectionName("PROJ RB " + uid)
                .build());
        registry.registerProjection(projection.getProjectionId());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), projection.getProjectionId()))
                .movie(movie)
                .projection(projection)
                .build());
        registry.registerMovieProjection(movie.getMovieId(), projection.getProjectionId());

        movieRelease = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(language)
                .certificate(certificate)
                .movieDuration(120)
                .releaseDate(LocalDate.of(2026, 10, 1))
                .build());
        registry.registerMovieRelease(movie.getMovieId(), 1L);

        LocalDate friday = LocalDate.of(2026, 10, 16);
        LocalDate thursday = LocalDate.of(2026, 10, 22);

        schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(friday.minusDays(5))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(schedule.getScheduleId());

        scheduleMovieRelease = scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId());

        show = showRepository.save(Show.builder()
                .scheduleId(schedule.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(movieRelease.getId().getMovieReleaseId())
                .auditoriumId(auditorium.getAuditoriumId())
                .projectionId(projection.getProjectionId())
                .showDate(friday)
                .showStartTime(LocalTime.of(10, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Scenario 1: Delete Schedule while Show exists throws ScheduleDependencyConflictException and preserves rows")
    void deleteScheduleWhileShowExistsRollsBack() {
        assertThatThrownBy(() -> scheduleService.deleteSchedule(schedule.getScheduleId(), hostUser.getUserId(), false))
                .isInstanceOf(ScheduleDependencyConflictException.class);

        assertThat(scheduleRepository.findById(schedule.getScheduleId())).isPresent();
        assertThat(scheduleMovieReleaseRepository.findById(scheduleMovieRelease.getId())).isPresent();
        assertThat(showRepository.findById(show.getShowId())).isPresent();
    }

    @Test
    @DisplayName("Scenario 2: Remove MovieRelease from Schedule while Show exists throws ScheduleDependencyConflictException and preserves rows")
    void removeMovieReleaseFromScheduleWhileShowExistsRollsBack() {
        assertThatThrownBy(() -> scheduleService.removeMovieReleaseFromSchedule(
                schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId(), hostUser.getUserId(), false))
                .isInstanceOf(ScheduleDependencyConflictException.class);

        assertThat(scheduleMovieReleaseRepository.findById(scheduleMovieRelease.getId())).isPresent();
        assertThat(showRepository.findById(show.getShowId())).isPresent();
    }

    @Test
    @DisplayName("Scenario 3: Delete Movie while Show exists throws MovieDependencyConflictException and preserves rows")
    void deleteMovieWhileShowExistsRollsBack() {
        assertThatThrownBy(() -> movieService.deleteMovie(movie.getMovieId()))
                .isInstanceOf(MovieDependencyConflictException.class);

        assertThat(movieRepository.findById(movie.getMovieId())).isPresent();
        assertThat(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(movie.getMovieId(), projection.getProjectionId())).isTrue();
        assertThat(showRepository.findById(show.getShowId())).isPresent();
    }

    @Test
    @DisplayName("Scenario 4: Delete MovieRelease while Show exists throws MovieReleaseDependencyConflictException and preserves rows")
    void deleteMovieReleaseWhileShowExistsRollsBack() {
        assertThatThrownBy(() -> movieReleaseService.deleteMovieRelease(movie.getMovieId(), movieRelease.getId().getMovieReleaseId()))
                .isInstanceOf(MovieReleaseDependencyConflictException.class);

        assertThat(movieReleaseRepository.findById(movieRelease.getId())).isPresent();
        assertThat(showRepository.findById(show.getShowId())).isPresent();
    }

    @Test
    @DisplayName("Scenario 5: Delete MovieRelease when ScheduleMovieRelease exists but Show does not throws MovieReleaseDependencyConflictException and preserves rows")
    void deleteMovieReleaseWhenScheduledWithoutShowRollsBack() {
        showRepository.delete(show);
        showRepository.flush();

        assertThatThrownBy(() -> movieReleaseService.deleteMovieRelease(movie.getMovieId(), movieRelease.getId().getMovieReleaseId()))
                .isInstanceOf(MovieReleaseDependencyConflictException.class);

        assertThat(movieReleaseRepository.findById(movieRelease.getId())).isPresent();
        assertThat(scheduleMovieReleaseRepository.findById(scheduleMovieRelease.getId())).isPresent();
    }

    @Test
    @DisplayName("Scenario 6: Delete Auditorium while Show exists throws AuditoriumDependencyConflictException and preserves rows")
    void deleteAuditoriumWhileShowExistsRollsBack() {
        assertThatThrownBy(() -> auditoriumService.deleteAuditorium(auditorium.getAuditoriumId(), hostUser.getUserId(), false))
                .isInstanceOf(AuditoriumDependencyConflictException.class);

        assertThat(auditoriumRepository.findById(auditorium.getAuditoriumId())).isPresent();
        assertThat(showRepository.findById(show.getShowId())).isPresent();
    }

    @Test
    @DisplayName("Scenario 7: Delete Projection while Show exists throws ProjectionDependencyConflictException and preserves rows")
    void deleteProjectionWhileShowExistsRollsBack() {
        assertThatThrownBy(() -> projectionService.deleteProjection(projection.getProjectionId()))
                .isInstanceOf(ProjectionDependencyConflictException.class);

        assertThat(projectionRepository.findById(projection.getProjectionId())).isPresent();
        assertThat(showRepository.findById(show.getShowId())).isPresent();
    }

    @Test
    @DisplayName("Scenario 8: Remove MovieProjection while Show exists throws ProjectionDependencyConflictException and preserves rows")
    void removeMovieProjectionWhileShowExistsRollsBack() {
        assertThatThrownBy(() -> movieProjectionService.removeProjectionFromMovie(movie.getMovieId(), projection.getProjectionId()))
                .isInstanceOf(ProjectionDependencyConflictException.class);

        assertThat(movieProjectionRepository.existsByIdMovieIdAndIdProjectionId(movie.getMovieId(), projection.getProjectionId())).isTrue();
        assertThat(showRepository.findById(show.getShowId())).isPresent();
    }
}

