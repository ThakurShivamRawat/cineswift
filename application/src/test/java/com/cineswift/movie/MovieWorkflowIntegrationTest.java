package com.cineswift.movie;

import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.service.MovieService;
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
import com.cineswift.show.api.model.ShowStatus;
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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MovieWorkflowIntegrationTest {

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
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MovieService movieService;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User adminUser;
    private User customerUser;
    private Language testLanguage;
    private Certificate testCertificate;
    private Genre testGenre;
    private Projection testProjection;

    private Long extractId(String response, String field) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + field + "\"\\s*:\\s*(\\d+)").matcher(response);
        if (m.find()) {
            return Long.parseLong(m.group(1));
        }
        throw new IllegalStateException("Field " + field + " not found in: " + response);
    }

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@movieflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@movieflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());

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

    private RequestPostProcessor customerAuth() {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(customerUser.getUserId().toString()).claim("role", "CUSTOMER"));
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
                .releaseDate(LocalDate.now().plusDays(7))
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build());
        if (registry != null) {
            registry.registerMovieRelease(movie.getMovieId(), releaseId);
        }
        return release;
    }

    @Test
    @DisplayName("Movie lifecycle: Deactivation cascades to all active releases; reactivation leaves releases inactive")
    void movieLifecycleCascadeAndIndependentReactivation() throws Exception {
        Movie movie = createActiveMovie("Cascade Lifecycle " + UUID.randomUUID());
        MovieRelease r1 = createActiveRelease(movie, 1L);
        MovieRelease r2 = createActiveRelease(movie, 2L);

        assertThat(movie.getMovieStatus()).isEqualTo(MovieStatus.ACTIVE);
        assertThat(r1.getReleaseStatus()).isEqualTo(MovieReleaseStatus.ACTIVE);
        assertThat(r2.getReleaseStatus()).isEqualTo(MovieReleaseStatus.ACTIVE);

        // 1. Deactivate movie
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        Movie refreshedMovie = movieRepository.findById(movie.getMovieId()).orElseThrow();
        assertThat(refreshedMovie.getMovieStatus()).isEqualTo(MovieStatus.INACTIVE);

        // Verify releases were cascaded to INACTIVE in that transaction
        MovieRelease refreshedR1 = movieReleaseRepository.findById(r1.getId()).orElseThrow();
        MovieRelease refreshedR2 = movieReleaseRepository.findById(r2.getId()).orElseThrow();
        assertThat(refreshedR1.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);
        assertThat(refreshedR2.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);

        // 2. Reactivate movie
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/reactivate")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieStatus").value("ACTIVE"));

        refreshedMovie = movieRepository.findById(movie.getMovieId()).orElseThrow();
        assertThat(refreshedMovie.getMovieStatus()).isEqualTo(MovieStatus.ACTIVE);

        // Verify releases remain INACTIVE (reactivating movie NEVER auto-reactivates releases)
        refreshedR1 = movieReleaseRepository.findById(r1.getId()).orElseThrow();
        refreshedR2 = movieReleaseRepository.findById(r2.getId()).orElseThrow();
        assertThat(refreshedR1.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);
        assertThat(refreshedR2.getReleaseStatus()).isEqualTo(MovieReleaseStatus.INACTIVE);
    }

    @Test
    @DisplayName("Movie deactivation is blocked when an active release has a SCHEDULED show")
    void movieDeactivationBlockedByScheduledShow() throws Exception {
        Movie movie = createActiveMovie("Blocked By Show " + UUID.randomUUID());
        MovieRelease release = createActiveRelease(movie, 1L);

        movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), testProjection.getProjectionId()))
                .movie(movie)
                .projection(testProjection)
                .build());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Show Block Cinema " + UUID.randomUUID())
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
                .fromDate(LocalDate.now().plusDays(1))
                .toDate(LocalDate.now().plusDays(5))
                .bookingStartDate(LocalDate.now().plusDays(1))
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
                .showStartTime(LocalTime.of(14, 0))
                .showDate(LocalDate.now().plusDays(2))
                .showStatus(ShowStatus.SCHEDULED)
                .build());

        registry.registerMovieProjection(movie.getMovieId(), testProjection.getProjectionId());
        registry.registerTheatre(theatre.getTheatreId());
        registry.registerAuditorium(auditorium.getAuditoriumId());
        registry.registerSchedule(schedule.getScheduleId());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId());
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        // Deactivation attempt must fail with 409 Conflict
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        // Movie remains ACTIVE
        Movie refreshedMovie = movieRepository.findById(movie.getMovieId()).orElseThrow();
        assertThat(refreshedMovie.getMovieStatus()).isEqualTo(MovieStatus.ACTIVE);

        // Cancel show
        show.setShowStatus(ShowStatus.CANCELLED);
        showRepository.save(show);

        // Now deactivation must succeed!
        mockMvc.perform(post("/api/movies/" + movie.getMovieId() + "/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        refreshedMovie = movieRepository.findById(movie.getMovieId()).orElseThrow();
        assertThat(refreshedMovie.getMovieStatus()).isEqualTo(MovieStatus.INACTIVE);
    }

    @Test
    @DisplayName("Physical deletion blocked by existing releases or dependencies, but succeeds when empty")
    void moviePhysicalDeletionRules() throws Exception {
        Movie movieWithRelease = createActiveMovie("With Release " + UUID.randomUUID());
        createActiveRelease(movieWithRelease, 1L);

        // Attempting to delete movie with releases must fail with 409 Conflict
        mockMvc.perform(delete("/api/movies/" + movieWithRelease.getMovieId())
                        .with(adminAuth()))
                .andExpect(status().isConflict());

        // Fresh empty movie without releases or shows can be deleted
        Movie emptyMovie = createActiveMovie("Empty Movie " + UUID.randomUUID());
        mockMvc.perform(delete("/api/movies/" + emptyMovie.getMovieId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(movieRepository.findById(emptyMovie.getMovieId())).isEmpty();
    }

    @Test
    @DisplayName("Non-unique movie titles: Creating multiple movies with identical titles succeeds")
    void nonUniqueMovieTitlesAllowed() throws Exception {
        String sharedTitle = "Duplicate Title " + UUID.randomUUID();

        Movie m1 = createActiveMovie(sharedTitle);
        Movie m2 = createActiveMovie(sharedTitle);

        assertThat(m1.getMovieId()).isNotEqualTo(m2.getMovieId());
        assertThat(m1.getMovieTitle()).isEqualTo(m2.getMovieTitle());

        // Also verify via POST /api/movies endpoint
        String payload = String.format("""
                {
                    "movieTitle": "%s",
                    "movieDescription": "Another instance"
                }
                """, sharedTitle);

        var res = mockMvc.perform(post("/api/movies")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movieTitle").value(sharedTitle))
                .andReturn();
        registry.registerMovie(extractId(res.getResponse().getContentAsString(), "movieId"));
    }

    @Test
    @DisplayName("Visibility: Inactive movies return 404 for customers, 200 for admins, accessible internally")
    void movieVisibilityFiltering() throws Exception {
        Movie movie = createActiveMovie("Visibility Test " + UUID.randomUUID());
        movie.setMovieStatus(MovieStatus.INACTIVE);
        movieRepository.save(movie);

        // Anonymous / Customer query -> 404 NOT FOUND
        mockMvc.perform(get("/api/movies/" + movie.getMovieId())
                        .with(customerAuth()))
                .andExpect(status().isNotFound());

        // Admin query -> 200 OK
        mockMvc.perform(get("/api/movies/" + movie.getMovieId())
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.movieId").value(movie.getMovieId()))
                .andExpect(jsonPath("$.movieStatus").value("INACTIVE"));

        // Internal service call -> returns movie unfiltered
        var internalResponse = movieService.getMovieById(movie.getMovieId());
        assertThat(internalResponse).isNotNull();
        assertThat(internalResponse.getMovieId()).isEqualTo(movie.getMovieId());
        assertThat(internalResponse.getMovieStatus()).isEqualTo(MovieStatus.INACTIVE);
    }
}
