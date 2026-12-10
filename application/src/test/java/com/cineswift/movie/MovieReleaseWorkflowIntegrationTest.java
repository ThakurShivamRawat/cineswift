package com.cineswift.movie;

import com.cineswift.common.exception.ConflictException;
import com.cineswift.movie.api.model.CertificateStatus;
import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.internal.model.Certificate;
import com.cineswift.movie.internal.model.Genre;
import com.cineswift.movie.internal.model.Language;
import com.cineswift.movie.internal.model.Movie;
import com.cineswift.movie.internal.model.MovieProjection;
import com.cineswift.movie.internal.model.MovieProjectionId;
import com.cineswift.movie.internal.model.MovieRelease;
import com.cineswift.movie.internal.model.MovieReleaseId;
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
import com.cineswift.show.api.dto.UpdateShowRequest;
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
import com.cineswift.test.util.TestFixtureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MovieReleaseWorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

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
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@relflow.com")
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

    private RequestPostProcessor adminAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(adminUser.getUserId().toString()).claim("role", "ADMIN"));
    }

    private RequestPostProcessor customerAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "CUSTOMER"));
    }

    private RequestPostProcessor hostAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "HOST"));
    }

    private Movie createActiveMovie(String title) {
        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle(title)
                .movieDescription("Test description")
                .movieStatus(MovieStatus.ACTIVE)
                .genres(Set.of(testGenre))
                .build());
        if (registry != null) {
            registry.registerMovie(movie.getMovieId());
        }
        return movie;
    }

    private MovieRelease createActiveRelease(Movie movie, Long releaseId) {
        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), releaseId))
                .movie(movie)
                .language(testLanguage)
                .certificate(testCertificate)
                .movieDuration(120)
                .releaseDate(LocalDate.now(clock).plusDays(7))
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerMovieRelease(movie.getMovieId(), releaseId);
        }
        return release;
    }

    @Test
    @DisplayName("MovieRelease lifecycle: Deactivation, reactivation, and reactivation rejection when parent movie is INACTIVE")
    void movieReleaseLifecycleAndParentActiveRule() throws Exception {
        Movie movie = createActiveMovie("Release Lifecycle Movie " + UUID.randomUUID());
        MovieRelease release = createActiveRelease(movie, 1L);

        // 1. Deactivate release -> 204 No Content
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        MovieRelease refreshedRelease = movieReleaseRepository.findById(release.getId()).orElseThrow();
        assertThat(refreshedRelease.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);

        // 2. Reactivate release when parent is ACTIVE -> 200 OK
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/reactivate")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releaseStatus").value("ACTIVE"));

        refreshedRelease = movieReleaseRepository.findById(release.getId()).orElseThrow();
        assertThat(refreshedRelease.getReleaseStatus()).isEqualTo(MovieReleaseStatus.ACTIVE);

        // 3. Deactivate parent movie, then release
        movie.setMovieStatus(MovieStatus.INACTIVE);
        movieRepository.save(movie);
        release.setReleaseStatus(MovieReleaseStatus.INACTIVE);
        movieReleaseRepository.save(release);

        // 4. Attempting to reactivate release when parent is INACTIVE must fail with 409 Conflict
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/reactivate")
                        .with(adminAuth()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("MovieRelease creation: Fails if parent movie is INACTIVE")
    void movieReleaseCreationRejectsInactiveMovie() throws Exception {
        Movie inactiveMovie = createActiveMovie("Inactive Parent " + UUID.randomUUID());
        inactiveMovie.setMovieStatus(MovieStatus.INACTIVE);
        movieRepository.save(inactiveMovie);

        String payload = String.format("""
                {
                    "languageId": %d,
                    "certificateId": %d,
                    "movieDuration": 130,
                    "releaseDate": "2026-12-01"
                }
                """, testLanguage.getLanguageId(), testCertificate.getCertificateId());

        mockMvc.perform(post("/api/movies/" + inactiveMovie.getMovieId() + "/releases")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("MovieRelease deactivation: Blocked by SCHEDULED show, succeeds when cancelled")
    void movieReleaseDeactivationBlockedByShow() throws Exception {
        Movie movie = createActiveMovie("Show Block Release " + UUID.randomUUID());
        MovieRelease release = createActiveRelease(movie, 1L);

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), testProjection.getProjectionId()))
                .movie(movie)
                .projection(testProjection)
                .build());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Release Guard Cinema " + UUID.randomUUID())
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
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());

        Show show = showRepository.save(Show.builder()
                .scheduleId(schedule.getScheduleId())
                .movieId(movie.getMovieId())
                .movieReleaseId(release.getId().getMovieReleaseId())
                .auditoriumId(auditorium.getAuditoriumId())
                .projectionId(testProjection.getProjectionId())
                .showStartTime(LocalTime.of(15, 0))
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        registry.registerMovieProjection(movie.getMovieId(), testProjection.getProjectionId());
        registry.registerTheatre(theatre.getTheatreId());
        registry.registerAuditorium(auditorium.getAuditoriumId());
        registry.registerSchedule(schedule.getScheduleId());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId());
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        // Deactivation attempt blocked
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Cancel show
        show.setShowStatus(ShowStatus.CANCELLED);
        showRepository.save(show);

        // Deactivation now succeeds
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        MovieRelease refreshed = movieReleaseRepository.findById(release.getId()).orElseThrow();
        assertThat(refreshed.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);
    }

    @Test
    @DisplayName("Show creation rejects inactive movie or inactive movie release")
    void showCreationRejectsInactiveMovieOrRelease() {
        Movie movie = createActiveMovie("Show Validation Movie " + UUID.randomUUID());
        MovieRelease release = createActiveRelease(movie, 1L);

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), testProjection.getProjectionId()))
                .movie(movie)
                .projection(testProjection)
                .build());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Show Create Cinema " + UUID.randomUUID())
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
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());

        registry.registerMovieProjection(movie.getMovieId(), testProjection.getProjectionId());
        registry.registerTheatre(theatre.getTheatreId());
        registry.registerAuditorium(auditorium.getAuditoriumId());
        registry.registerSchedule(schedule.getScheduleId());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId());

        // Deactivate release
        release.setReleaseStatus(MovieReleaseStatus.INACTIVE);
        movieReleaseRepository.save(release);

        CreateShowRequest request = new CreateShowRequest(
                schedule.getScheduleId(),
                movie.getMovieId(),
                release.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                testProjection.getProjectionId(),
                LocalDate.now(clock).plusDays(2),
                LocalTime.of(10, 0)
        );

        // Fails because release is INACTIVE
        assertThatThrownBy(() -> showService.createShow(request, adminUser.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("is INACTIVE");

        // Reactivate release, deactivate movie
        release.setReleaseStatus(MovieReleaseStatus.ACTIVE);
        movieReleaseRepository.save(release);
        movie.setMovieStatus(MovieStatus.INACTIVE);
        movieRepository.save(movie);

        // Fails because movie is INACTIVE
        assertThatThrownBy(() -> showService.createShow(request, adminUser.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("is INACTIVE");
    }

    @Test
    @DisplayName("Show update rejects updating to inactive movie or inactive movie release")
    void showUpdateRejectsInactiveMovieOrRelease() {
        Movie movie1 = createActiveMovie("Show Update Movie 1 " + UUID.randomUUID());
        MovieRelease release1 = createActiveRelease(movie1, 1L);

        Movie movie2 = createActiveMovie("Show Update Movie 2 " + UUID.randomUUID());
        MovieRelease release2 = createActiveRelease(movie2, 1L);

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie1.getMovieId(), testProjection.getProjectionId()))
                .movie(movie1)
                .projection(testProjection)
                .build());

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie2.getMovieId(), testProjection.getProjectionId()))
                .movie(movie2)
                .projection(testProjection)
                .build());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Show Update Cinema " + UUID.randomUUID())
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
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie1.getMovieId(), release1.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie2.getMovieId(), release2.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());

        Show show = showRepository.save(Show.builder()
                .scheduleId(schedule.getScheduleId())
                .movieId(movie1.getMovieId())
                .movieReleaseId(release1.getId().getMovieReleaseId())
                .auditoriumId(auditorium.getAuditoriumId())
                .projectionId(testProjection.getProjectionId())
                .showStartTime(LocalTime.of(12, 0))
                .showDate(LocalDate.now(clock).plusDays(2))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        registry.registerMovieProjection(movie1.getMovieId(), testProjection.getProjectionId());
        registry.registerMovieProjection(movie2.getMovieId(), testProjection.getProjectionId());
        registry.registerTheatre(theatre.getTheatreId());
        registry.registerAuditorium(auditorium.getAuditoriumId());
        registry.registerSchedule(schedule.getScheduleId());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie1.getMovieId(), release1.getId().getMovieReleaseId());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie2.getMovieId(), release2.getId().getMovieReleaseId());
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        // Target release2 is INACTIVE
        release2.setReleaseStatus(MovieReleaseStatus.INACTIVE);
        movieReleaseRepository.save(release2);

        UpdateShowRequest updateRequest = new UpdateShowRequest(
                schedule.getScheduleId(),
                movie2.getMovieId(),
                release2.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                testProjection.getProjectionId(),
                LocalDate.now(clock).plusDays(2),
                LocalTime.of(13, 0),
                ShowStatus.SCHEDULED
        );

        // Update must fail because target release is INACTIVE
        assertThatThrownBy(() -> showService.updateShow(show.getShowId(), updateRequest, adminUser.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("is INACTIVE");

        // Reactivate release2, deactivate movie2
        release2.setReleaseStatus(MovieReleaseStatus.ACTIVE);
        movieReleaseRepository.save(release2);
        movie2.setMovieStatus(MovieStatus.INACTIVE);
        movieRepository.save(movie2);

        // Update must fail because target movie is INACTIVE
        assertThatThrownBy(() -> showService.updateShow(show.getShowId(), updateRequest, adminUser.getUserId(), true))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("is INACTIVE");
    }

    @Test
    @DisplayName("MovieRelease reactivation fails with 409 Conflict when associated language is INACTIVE")
    void reactivateReleaseRejectsInactiveLanguage() throws Exception {
        Movie movie = createActiveMovie("Reactivate Lang Movie " + UUID.randomUUID());
        MovieRelease release = createActiveRelease(movie, 1L);

        // Deactivate release
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        // Deactivate language
        testLanguage.setLanguageStatus(LanguageStatus.INACTIVE);
        languageRepository.save(testLanguage);

        // Reactivation must fail with 409 Conflict
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/reactivate")
                        .with(adminAuth()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("MovieRelease reactivation fails with 409 Conflict when associated certificate is INACTIVE")
    void reactivateReleaseRejectsInactiveCertificate() throws Exception {
        Movie movie = createActiveMovie("Reactivate Cert Movie " + UUID.randomUUID());
        MovieRelease release = createActiveRelease(movie, 1L);

        // Deactivate release
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        // Deactivate certificate
        testCertificate.setCertificateStatus(CertificateStatus.INACTIVE);
        certificateRepository.save(testCertificate);

        // Reactivation must fail with 409 Conflict
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/reactivate")
                        .with(adminAuth()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("MovieRelease reactivation is idempotent when release is already ACTIVE")
    void reactivateReleaseAlreadyActiveIsIdempotent() throws Exception {
        Movie movie = createActiveMovie("Idempotent Reactivate Movie " + UUID.randomUUID());
        MovieRelease release = createActiveRelease(movie, 1L);

        // Release is already ACTIVE -> reactivate returns 200 OK
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/reactivate")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.releaseStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("MovieRelease visibility: Customer and Host see ACTIVE only and receive 404 for INACTIVE; Admin sees all")
    void inactiveMovieReleaseVisibilityAndDirectAccessRules() throws Exception {
        User customer = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@vis.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        User host = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1990, 3, 10))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@vis.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        Movie movie = createActiveMovie("Visibility Movie " + UUID.randomUUID());
        MovieRelease rel1 = createActiveRelease(movie, 1L); // ACTIVE
        MovieRelease rel2 = createActiveRelease(movie, 2L); // Will be INACTIVE
        rel2.setReleaseStatus(MovieReleaseStatus.INACTIVE);
        movieReleaseRepository.save(rel2);

        // 1. Collection retrieval for CUSTOMER: excludes INACTIVE
        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases")
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].movieReleaseId").value(1L))
                .andExpect(jsonPath("$[0].releaseStatus").value("ACTIVE"));

        // 2. Collection retrieval for HOST: excludes INACTIVE
        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases")
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].movieReleaseId").value(1L))
                .andExpect(jsonPath("$[0].releaseStatus").value("ACTIVE"));

        // 3. Collection retrieval for ADMIN: includes INACTIVE
        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // 4. Individual retrieval of INACTIVE release: CUSTOMER gets 404 Not Found
        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases/2")
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isNotFound());

        // 5. Individual retrieval of INACTIVE release: HOST gets 404 Not Found
        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases/2")
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isNotFound());

        // 6. Individual retrieval of INACTIVE release: ADMIN gets 200 OK
        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases/2")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieReleaseId").value(2L))
                .andExpect(jsonPath("$.releaseStatus").value("INACTIVE"));

        // 7. Individual retrieval of ACTIVE release: works for all roles
        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases/1")
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieReleaseId").value(1L));

        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases/1")
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieReleaseId").value(1L));

        mockMvc.perform(get("/api/movies/" + movie.getMovieId() + "/releases/1")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieReleaseId").value(1L));
    }

    @Test
    @DisplayName("Customer and Host cannot reactivate release (403 Forbidden)")
    void customerAndHostCannotReactivateRelease() throws Exception {
        User customer = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@perm.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customer.getUserId());

        User host = userRepository.save(User.builder()
                .userFullName("Host " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1990, 3, 10))
                .userEmail("host_" + UUID.randomUUID().toString().substring(0, 8) + "@perm.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(host.getUserId());

        Movie movie = createActiveMovie("Perm Movie " + UUID.randomUUID());
        MovieRelease release = createActiveRelease(movie, 1L);

        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/reactivate")
                        .with(customerAuth(customer.getUserId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/releases/1/reactivate")
                        .with(hostAuth(host.getUserId())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Unauthenticated access to movie releases returns 401 Unauthorized")
    void unauthenticatedAccessRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/movies/1/releases"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/movies/1/releases/1"))
                .andExpect(status().isUnauthorized());
    }
}
