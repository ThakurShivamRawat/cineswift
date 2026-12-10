package com.cineswift.show;

import com.cineswift.common.util.DatabaseConstraintUtils;
import com.cineswift.test.util.TestFixtureRegistry;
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
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class ShowDatabaseConstraintsIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
    private TransactionTemplate transactionTemplate;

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

    @BeforeEach
    void setupValidBaseline() {
        registry = registryProvider.getObject();

        String uid = UUID.randomUUID().toString().substring(0, 8);

        hostUser = userRepository.save(User.builder()
                .userFullName("FK Host")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail("fk_host_" + uid + "@example.com")
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(hostUser.getUserId());

        theatre = theatreRepository.save(Theatre.builder()
                .theatreName("FK Cine " + uid)
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("KA")
                .city("BLR")
                .locality("Koramangala")
                .addressLine("100 Feet Rd")
                .pincode("560034")
                .ownerUserId(hostUser.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi FK")
                .rows(10)
                .columns(15)
                .build());
        registry.registerAuditorium(auditorium.getAuditoriumId());

        Language language = languageRepository.save(Language.builder()
                .languageName("Lang " + uid)
                .build());
        registry.registerLanguage(language.getLanguageId());

        Certificate certificate = certificateRepository.save(Certificate.builder()
                .certificateSymbol("U " + uid)
                .certificateDescription("Universal")
                .build());
        registry.registerCertificate(certificate.getCertificateId());

        movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie " + uid)
                .movieDescription("Description")
                .build());
        registry.registerMovie(movie.getMovieId());

        projection = projectionRepository.save(Projection.builder()
                .projectionName("Proj " + uid)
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

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId());
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("PostgreSQL system catalog verifies all 6 Show foreign keys exist with restrictive delete action")
    void catalogVerifiesAllSixShowForeignKeys() {
        String query = """
                SELECT c.conname,
                       c.confdeltype::text AS confdeltype
                FROM pg_constraint c
                JOIN pg_class t ON c.conrelid = t.oid
                WHERE t.relname = 'shows' AND c.contype = 'f'
                """;

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(query);
        Map<String, String> fks = rows.stream()
                .collect(java.util.stream.Collectors.toMap(
                        r -> (String) r.get("conname"),
                        r -> (String) r.get("confdeltype")
                ));

        List<String> expectedFks = List.of(
                "fk_shows_schedule",
                "fk_shows_movie_release",
                "fk_shows_schedule_movie_release",
                "fk_shows_auditorium",
                "fk_shows_projection",
                "fk_shows_movie_projection"
        );

        for (String fk : expectedFks) {
            assertThat(fks).containsKey(fk);
            String delType = fks.get(fk);
            assertThat(delType).isIn("r", "a");
        }
    }

    @Test
    @DisplayName("Enforces fk_shows_schedule on invalid schedule_id")
    void enforcesFkShowsSchedule() {
        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            jdbcTemplate.update("""
                    INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at)
                    VALUES (-999, ?, ?, ?, ?, '2026-10-16', '10:00:00', 'SCHEDULED', NOW(), NOW())
                    """,
                    movie.getMovieId(),
                    movieRelease.getId().getMovieReleaseId(),
                    auditorium.getAuditoriumId(),
                    projection.getProjectionId()
            );
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_shows_schedule")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_shows_movie_release on invalid (movie_id, movie_release_id)")
    void enforcesFkShowsMovieRelease() {
        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            jdbcTemplate.update("""
                    INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at)
                    VALUES (?, ?, -999, ?, ?, '2026-10-16', '10:00:00', 'SCHEDULED', NOW(), NOW())
                    """,
                    schedule.getScheduleId(),
                    movie.getMovieId(),
                    auditorium.getAuditoriumId(),
                    projection.getProjectionId()
            );
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_shows_movie_release")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_shows_schedule_movie_release when movie_release not in schedule")
    void enforcesFkShowsScheduleMovieRelease() {
        // Create another movie release that is NOT part of the schedule
        Language lang = languageRepository.save(Language.builder().languageName("Other " + UUID.randomUUID()).build());
        Certificate cert = certificateRepository.save(Certificate.builder().certificateSymbol("O " + UUID.randomUUID()).certificateDescription("Desc").build());
        MovieRelease otherRelease = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 2L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .movieDuration(100)
                .releaseDate(LocalDate.of(2026, 10, 1))
                .build());
        registry.registerLanguage(lang.getLanguageId());
        registry.registerCertificate(cert.getCertificateId());
        registry.registerMovieRelease(movie.getMovieId(), 2L);

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            jdbcTemplate.update("""
                    INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, '2026-10-16', '10:00:00', 'SCHEDULED', NOW(), NOW())
                    """,
                    schedule.getScheduleId(),
                    movie.getMovieId(),
                    otherRelease.getId().getMovieReleaseId(),
                    auditorium.getAuditoriumId(),
                    projection.getProjectionId()
            );
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_shows_schedule_movie_release")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_shows_auditorium on invalid auditorium_id")
    void enforcesFkShowsAuditorium() {
        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            jdbcTemplate.update("""
                    INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at)
                    VALUES (?, ?, ?, -999, ?, '2026-10-16', '10:00:00', 'SCHEDULED', NOW(), NOW())
                    """,
                    schedule.getScheduleId(),
                    movie.getMovieId(),
                    movieRelease.getId().getMovieReleaseId(),
                    projection.getProjectionId()
            );
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_shows_auditorium")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_shows_projection on invalid projection_id")
    void enforcesFkShowsProjection() {
        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            jdbcTemplate.update("""
                    INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, -999, '2026-10-16', '10:00:00', 'SCHEDULED', NOW(), NOW())
                    """,
                    schedule.getScheduleId(),
                    movie.getMovieId(),
                    movieRelease.getId().getMovieReleaseId(),
                    auditorium.getAuditoriumId()
            );
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_shows_projection")).isTrue());
    }

    @Test
    @DisplayName("Enforces fk_shows_movie_projection when projection not associated with movie")
    void enforcesFkShowsMovieProjection() {
        Projection otherProj = projectionRepository.save(Projection.builder()
                .projectionName("Unlinked Proj " + UUID.randomUUID())
                .build());
        registry.registerProjection(otherProj.getProjectionId());

        assertThatThrownBy(() -> transactionTemplate.execute(status -> {
            jdbcTemplate.update("""
                    INSERT INTO shows (schedule_id, movie_id, movie_release_id, auditorium_id, projection_id, show_date, show_start_time, show_status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, '2026-10-16', '10:00:00', 'SCHEDULED', NOW(), NOW())
                    """,
                    schedule.getScheduleId(),
                    movie.getMovieId(),
                    movieRelease.getId().getMovieReleaseId(),
                    auditorium.getAuditoriumId(),
                    otherProj.getProjectionId()
            );
            return null;
        })).isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(ex -> assertThat(DatabaseConstraintUtils.isConstraintViolation(
                        (DataIntegrityViolationException) ex, "fk_shows_movie_projection")).isTrue());
    }
}

