package com.cineswift.show;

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
import com.cineswift.show.api.dto.UpdateShowRequest;
import com.cineswift.show.api.model.ShowStatus;
import com.cineswift.show.internal.model.Show;
import com.cineswift.show.internal.repository.ShowRepository;
import com.cineswift.test.util.TestFixtureRegistry;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ShowTerminalStateIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;
    private User hostUser;
    private Long scheduleId;
    private Long movieId;
    private Long releaseId;
    private Long auditoriumId;
    private Long projectionId;
    private LocalDate showDate;

    private RequestPostProcessor hostAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "HOST"));
    }

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();
        String uid = UUID.randomUUID().toString().substring(0, 8);

        hostUser = userRepository.save(User.builder()
                .userFullName("Term Host " + uid)
                .userEmail("term_h_" + uid + "@test.com")
                .userDob(LocalDate.of(1990, 1, 1))
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(hostUser.getUserId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Term Theatre " + uid)
                .theatreStatus(TheatreStatus.ACTIVE)
                .city("BLR")
                .state("KA")
                .locality("Loc")
                .addressLine("Line")
                .pincode("560001")
                .theatreLatitude(12.9)
                .theatreLongitude(77.6)
                .ownerUserId(hostUser.getUserId())
                .build());
        registry.registerTheatre(theatre.getTheatreId());

        Auditorium auditorium = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Audi " + uid)
                .rows(10)
                .columns(10)
                .build());
        registry.registerAuditorium(auditorium.getAuditoriumId());
        auditoriumId = auditorium.getAuditoriumId();

        Language language = languageRepository.save(Language.builder().languageName("Lang " + uid).build());
        registry.registerLanguage(language.getLanguageId());

        Certificate certificate = certificateRepository.save(Certificate.builder().certificateSymbol("U " + uid).certificateDescription("Universal").build());
        registry.registerCertificate(certificate.getCertificateId());

        Movie movie = movieRepository.save(Movie.builder().movieTitle("Movie " + uid).movieDescription("Desc").build());
        registry.registerMovie(movie.getMovieId());
        movieId = movie.getMovieId();

        Projection projection = projectionRepository.save(Projection.builder().projectionName("Proj " + uid).build());
        registry.registerProjection(projection.getProjectionId());
        projectionId = projection.getProjectionId();

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movieId, projectionId))
                .movie(movie)
                .projection(projection)
                .build());
        registry.registerMovieProjection(movieId, projectionId);

        releaseId = 1L;
        movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movieId, releaseId))
                .movie(movie)
                .language(language)
                .certificate(certificate)
                .movieDuration(120)
                .releaseDate(LocalDate.of(2026, 9, 1))
                .build());
        registry.registerMovieRelease(movieId, releaseId);

        LocalDate today = LocalDate.now(clock);
        showDate = today.plusDays(5);

        Schedule schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(showDate)
                .toDate(showDate.plusDays(6))
                .bookingStartDate(today.minusDays(1))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(schedule.getScheduleId());
        scheduleId = schedule.getScheduleId();

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(scheduleId, movieId, releaseId))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(scheduleId, movieId, releaseId);
    }

    @AfterEach
    void tearDown() {
        if (registry != null) {
            registry.cleanUp();
        }
    }

    @Test
    @DisplayName("Task 5: CANCELLED and COMPLETED shows are terminal and read-only; updateShow returns 409 Conflict")
    void testTerminalShowsRejectUpdates() throws Exception {
        // 1. Create a CANCELLED show
        Show cancelledShow = showRepository.save(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(showDate)
                .showStartTime(LocalTime.of(12, 0))
                .showStatus(ShowStatus.CANCELLED)
                .cancellationReason("Cancelled due to maintenance")
                .build());
        registry.registerShow(cancelledShow.getShowId());
        registry.registerShowInventoryCache(cancelledShow.getShowId());

        String updateJson = String.format("""
                {
                    "scheduleId": %d,
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "14:00:00",
                    "showStatus": "SCHEDULED"
                }
                """, scheduleId, movieId, releaseId, auditoriumId, projectionId, showDate);

        mockMvc.perform(put("/api/shows/" + cancelledShow.getShowId())
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isConflict());

        // 2. Create a COMPLETED show
        Show completedShow = showRepository.save(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(showDate)
                .showStartTime(LocalTime.of(15, 0))
                .showStatus(ShowStatus.COMPLETED)
                .build());
        registry.registerShow(completedShow.getShowId());
        registry.registerShowInventoryCache(completedShow.getShowId());

        mockMvc.perform(put("/api/shows/" + completedShow.getShowId())
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Task 5: updateShow cannot manually transition a SCHEDULED show to CANCELLED or COMPLETED (409 Conflict)")
    void testCannotManuallyTransitionToTerminalStatusViaUpdate() throws Exception {
        Show scheduledShow = showRepository.save(Show.builder()
                .scheduleId(scheduleId)
                .movieId(movieId)
                .movieReleaseId(releaseId)
                .auditoriumId(auditoriumId)
                .projectionId(projectionId)
                .showDate(showDate)
                .showStartTime(LocalTime.of(18, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(scheduledShow.getShowId());
        registry.registerShowInventoryCache(scheduledShow.getShowId());

        // Attempt manual transition to CANCELLED via update
        String toCancelledJson = String.format("""
                {
                    "scheduleId": %d,
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "18:00:00",
                    "showStatus": "CANCELLED"
                }
                """, scheduleId, movieId, releaseId, auditoriumId, projectionId, showDate);

        mockMvc.perform(put("/api/shows/" + scheduledShow.getShowId())
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toCancelledJson))
                .andExpect(status().isConflict());

        // Attempt manual transition to COMPLETED via update
        String toCompletedJson = String.format("""
                {
                    "scheduleId": %d,
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "18:00:00",
                    "showStatus": "COMPLETED"
                }
                """, scheduleId, movieId, releaseId, auditoriumId, projectionId, showDate);

        mockMvc.perform(put("/api/shows/" + scheduledShow.getShowId())
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toCompletedJson))
                .andExpect(status().isConflict());
    }
}
