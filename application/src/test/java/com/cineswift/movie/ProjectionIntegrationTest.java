package com.cineswift.movie;

import com.cineswift.movie.api.model.CertificateStatus;
import com.cineswift.movie.api.model.LanguageStatus;
import com.cineswift.movie.api.model.MovieReleaseStatus;
import com.cineswift.movie.api.model.MovieStatus;
import com.cineswift.movie.api.model.ProjectionStatus;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProjectionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProjectionRepository projectionRepository;

    @Autowired
    private MovieProjectionRepository movieProjectionRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private MovieReleaseRepository movieReleaseRepository;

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
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User adminUser;
    private User customerUser;

    @BeforeEach
    void setUp() {
        registry = registryProvider.getObject();

        adminUser = userRepository.save(User.builder()
                .userFullName("Admin " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1985, 5, 20))
                .userEmail("admin_" + UUID.randomUUID().toString().substring(0, 8) + "@projflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.ADMIN)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(adminUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Cust " + UUID.randomUUID().toString().substring(0, 6))
                .userDob(LocalDate.of(1995, 8, 15))
                .userEmail("cust_" + UUID.randomUUID().toString().substring(0, 8) + "@projflow.com")
                .passwordHash(passwordEncoder.encode("Pass123!"))
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());
    }

    @AfterEach
    void tearDown() {
        registry.cleanUp();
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

    private Projection createTestProjection(String name, ProjectionStatus status) {
        Projection p = projectionRepository.save(Projection.builder()
                .projectionName(name)
                .projectionStatus(status)
                .build());
        registry.registerProjection(p.getProjectionId());
        return p;
    }

    @Test
    @DisplayName("Public GET /api/projections returns only active projections sorted by name ASC")
    void publicGetAllProjectionsReturnsOnlyActiveSorted() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        createTestProjection("Z_PROJ_" + tag, ProjectionStatus.ACTIVE);
        createTestProjection("A_PROJ_" + tag, ProjectionStatus.ACTIVE);
        createTestProjection("M_INACTIVE_" + tag, ProjectionStatus.INACTIVE);

        mockMvc.perform(get("/api/projections"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].projectionName", hasItem("A_PROJ_" + tag)))
                .andExpect(jsonPath("$[*].projectionName", hasItem("Z_PROJ_" + tag)))
                .andExpect(jsonPath("$[*].projectionName", not(hasItem("M_INACTIVE_" + tag))));
    }

    @Test
    @DisplayName("Admin GET /api/projections returns all active and inactive projections")
    void adminGetAllProjectionsReturnsAll() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        createTestProjection("ACT_" + tag, ProjectionStatus.ACTIVE);
        createTestProjection("INACT_" + tag, ProjectionStatus.INACTIVE);

        mockMvc.perform(get("/api/projections").with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].projectionName", hasItem("ACT_" + tag)))
                .andExpect(jsonPath("$[*].projectionName", hasItem("INACT_" + tag)));
    }

    @Test
    @DisplayName("Public GET /api/projections/{id} returns 200 for ACTIVE projection")
    void publicGetProjectionByIdActiveReturnsOk() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection p = createTestProjection("ACTIVE_" + tag, ProjectionStatus.ACTIVE);

        mockMvc.perform(get("/api/projections/" + p.getProjectionId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectionId").value(p.getProjectionId()))
                .andExpect(jsonPath("$.projectionName").value("ACTIVE_" + tag))
                .andExpect(jsonPath("$.projectionStatus").value("ACTIVE"));
    }

    @Test
    @DisplayName("Public and Customer GET /api/projections/{id} returns 404 for INACTIVE projection")
    void publicAndCustomerGetProjectionByIdInactiveReturns404() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection p = createTestProjection("INACT_" + tag, ProjectionStatus.INACTIVE);

        mockMvc.perform(get("/api/projections/" + p.getProjectionId()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/projections/" + p.getProjectionId()).with(customerAuth()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Admin GET /api/projections/{id} returns 200 for INACTIVE projection")
    void adminGetProjectionByIdInactiveReturnsOk() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection p = createTestProjection("INACT_" + tag, ProjectionStatus.INACTIVE);

        mockMvc.perform(get("/api/projections/" + p.getProjectionId()).with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectionId").value(p.getProjectionId()))
                .andExpect(jsonPath("$.projectionStatus").value("INACTIVE"));
    }

    @Test
    @DisplayName("Admin create projection normalizes name to uppercase, trims whitespace, and sets ACTIVE")
    void adminCreateProjectionNormalizesAndSetsActive() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toLowerCase();
        String json = "{\"projectionName\": \"  format_" + tag + "  \"}";

        String responseBody = mockMvc.perform(post("/api/projections")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.projectionName").value("FORMAT_" + tag.toUpperCase()))
                .andExpect(jsonPath("$.projectionStatus").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();

        Long createdId = com.jayway.jsonpath.JsonPath.parse(responseBody).read("$.projectionId", Long.class);
        registry.registerProjection(createdId);
    }

    @Test
    @DisplayName("Admin create projection rejects duplicate case-insensitively with 409 Conflict")
    void adminCreateProjectionDuplicateCaseInsensitiveThrowsConflict() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        createTestProjection("UNIQUE_FMT_" + tag, ProjectionStatus.ACTIVE);

        String json = "{\"projectionName\": \"  unique_fmt_" + tag.toLowerCase() + "  \"}";
        mockMvc.perform(post("/api/projections")
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Anonymous and Customer cannot mutate projections")
    void nonAdminMutationsRejected() throws Exception {
        String json = "{\"projectionName\": \"TEST_MUT\"}";

        mockMvc.perform(post("/api/projections").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/projections").with(customerAuth()).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin update projection normalizes name")
    void adminUpdateProjectionSuccess() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection p = createTestProjection("OLD_NAME_" + tag, ProjectionStatus.ACTIVE);

        String json = "{\"projectionName\": \"  new_name_" + tag.toLowerCase() + "  \"}";
        mockMvc.perform(put("/api/projections/" + p.getProjectionId())
                        .with(adminAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectionName").value("NEW_NAME_" + tag));
    }

    @Test
    @DisplayName("Admin deactivates and reactivates projection")
    void adminDeactivateAndReactivateProjection() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection p = createTestProjection("DEACT_TEST_" + tag, ProjectionStatus.ACTIVE);

        // Deactivate -> 204 No Content
        mockMvc.perform(post("/api/projections/" + p.getProjectionId() + "/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        Projection refreshed = projectionRepository.findById(p.getProjectionId()).orElseThrow();
        assertThat(refreshed.getProjectionStatus()).isEqualTo(ProjectionStatus.INACTIVE);

        // Reactivate -> 200 OK
        mockMvc.perform(post("/api/projections/" + p.getProjectionId() + "/reactivate")
                        .with(adminAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectionStatus").value("ACTIVE"));

        refreshed = projectionRepository.findById(p.getProjectionId()).orElseThrow();
        assertThat(refreshed.getProjectionStatus()).isEqualTo(ProjectionStatus.ACTIVE);
    }

    @Test
    @DisplayName("Deactivation blocked by active SCHEDULED show")
    void deactivationBlockedByScheduledShow() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection p = createTestProjection("SHOW_BLOCK_" + tag, ProjectionStatus.ACTIVE);

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Show Block Movie " + tag)
                .movieStatus(MovieStatus.ACTIVE)
                .build());
        registry.registerMovie(movie.getMovieId());

        Language lang = languageRepository.save(Language.builder()
                .languageName("Lang_" + tag)
                .languageStatus(LanguageStatus.ACTIVE)
                .build());
        registry.registerLanguage(lang.getLanguageId());

        Certificate cert = certificateRepository.save(Certificate.builder()
                .certificateSymbol("C_" + tag)
                .certificateStatus(CertificateStatus.ACTIVE)
                .build());
        registry.registerCertificate(cert.getCertificateId());

        MovieRelease release = movieReleaseRepository.save(MovieRelease.builder()
                .id(new MovieReleaseId(movie.getMovieId(), 1L))
                .movie(movie)
                .language(lang)
                .certificate(cert)
                .movieDuration(120)
                .releaseDate(LocalDate.now())
                .releaseStatus(MovieReleaseStatus.ACTIVE)
                .build());

        MovieProjection mp = movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), p.getProjectionId()))
                .movie(movie)
                .projection(p)
                .build());
        registry.registerMovieProjection(mp.getId());

        Theatre theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Block Theatre " + tag)
                .theatreLatitude(12.92)
                .theatreLongitude(77.62)
                .theatreStatus(TheatreStatus.ACTIVE)
                .state("Karnataka")
                .city("Bangalore")
                .locality("HSR")
                .addressLine("Sector 1")
                .pincode("560102")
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
                .fromDate(LocalDate.now().plusDays(1))
                .toDate(LocalDate.now().plusDays(5))
                .bookingStartDate(LocalDate.now().plusDays(1))
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(schedule.getScheduleId());

        ScheduleMovieRelease smr = scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), release.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(smr.getId());

        // Create a scheduled show referencing this projection
        Show show = showRepository.save(Show.builder()
                .scheduleId(schedule.getScheduleId())
                .auditoriumId(auditorium.getAuditoriumId())
                .movieId(movie.getMovieId())
                .movieReleaseId(release.getId().getMovieReleaseId())
                .projectionId(p.getProjectionId())
                .showDate(LocalDate.now().plusDays(2))
                .showStartTime(LocalTime.of(14, 0))
                .showStatus(ShowStatus.SCHEDULED)
                .build());
        registry.registerShow(show.getShowId());
        registry.registerShowInventoryCache(show.getShowId());

        mockMvc.perform(post("/api/projections/" + p.getProjectionId() + "/deactivate")
                        .with(adminAuth()))
                .andExpect(status().isConflict());

        Projection unchanged = projectionRepository.findById(p.getProjectionId()).orElseThrow();
        assertThat(unchanged.getProjectionStatus()).isEqualTo(ProjectionStatus.ACTIVE);
    }

    @Test
    @DisplayName("Delete projection blocked when movie projection exists")
    void deleteProjectionBlockedByMovieProjection() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection p = createTestProjection("DEL_BLOCK_" + tag, ProjectionStatus.ACTIVE);

        Movie movie = movieRepository.save(Movie.builder()
                .movieTitle("Movie Proj " + tag)
                .build());
        registry.registerMovie(movie.getMovieId());

        MovieProjection mp = movieProjectionRepository.save(MovieProjection.builder()
                .id(new MovieProjectionId(movie.getMovieId(), p.getProjectionId()))
                .movie(movie)
                .projection(p)
                .build());
        registry.registerMovieProjection(mp.getId());

        mockMvc.perform(delete("/api/projections/" + p.getProjectionId())
                        .with(adminAuth()))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Delete projection succeeds when unreferenced")
    void deleteProjectionSucceedsWhenUnreferenced() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
        Projection p = createTestProjection("DEL_OK_" + tag, ProjectionStatus.ACTIVE);

        mockMvc.perform(delete("/api/projections/" + p.getProjectionId())
                        .with(adminAuth()))
                .andExpect(status().isNoContent());

        assertThat(projectionRepository.findById(p.getProjectionId())).isEmpty();
    }
}
