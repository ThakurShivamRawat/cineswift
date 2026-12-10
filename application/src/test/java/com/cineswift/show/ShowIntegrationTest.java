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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ShowIntegrationTest {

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
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectProvider<TestFixtureRegistry> registryProvider;

    private TestFixtureRegistry registry;

    private User hostUser;
    private User customerUser;
    private Theatre theatre;
    private Auditorium auditorium;
    private Movie movie;
    private Projection projection;
    private MovieRelease movieRelease;
    private Schedule schedule;

    @AfterEach
    void tearDown() {
        if (registry != null) {
            if (schedule != null) {
                showRepository.findByScheduleId(schedule.getScheduleId()).forEach(s -> {
                    registry.registerShow(s.getShowId());
                    registry.registerShowInventoryCache(s.getShowId());
                });
            }
            registry.cleanUp();
        }
    }

    private RequestPostProcessor hostAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_HOST"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "HOST"));
    }

    private RequestPostProcessor customerAuth(Long userId) {
        return jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))
                .jwt(j -> j.subject(userId.toString()).claim("role", "CUSTOMER"));
    }

    private Long extractId(String response, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*(\\d+)").matcher(response);
        if (m.find()) {
            return Long.parseLong(m.group(1));
        }
        throw new IllegalStateException("Field " + field + " not found in: " + response);
    }

    @BeforeEach
    void setupData() {
        registry = registryProvider.getObject();

        String uid = UUID.randomUUID().toString().substring(0, 8);

        hostUser = userRepository.save(User.builder()
                .userFullName("Show Host")
                .userDob(LocalDate.of(1990, 1, 1))
                .userEmail("show_host_" + uid + "@example.com")
                .passwordHash("hash")
                .userRole(UserRole.HOST)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(hostUser.getUserId());

        customerUser = userRepository.save(User.builder()
                .userFullName("Show Customer")
                .userDob(LocalDate.of(1995, 5, 20))
                .userEmail("show_cust_" + uid + "@example.com")
                .passwordHash("hash")
                .userRole(UserRole.CUSTOMER)
                .userAccountStatus(UserAccountStatus.ACTIVE)
                .build());
        registry.registerUser(customerUser.getUserId());

        theatre = theatreRepository.save(Theatre.builder()
                .theatreName("Show Cine " + uid)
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
                .auditoriumName("Audi 1")
                .rows(10)
                .columns(15)
                .build());
        registry.registerAuditorium(auditorium.getAuditoriumId());

        Long secId = jdbcTemplate.queryForObject(
                "INSERT INTO sections (auditorium_id, section_name, created_at, updated_at) VALUES (?, 'Standard', NOW(), NOW()) RETURNING section_id",
                Long.class, auditorium.getAuditoriumId());
        registry.registerSection(secId);
        jdbcTemplate.execute(
                "INSERT INTO seats (section_id, row_name, seat_position, grid_row, grid_col, created_at, updated_at) VALUES (" + secId + ", 'A', 1, 0, 0, NOW(), NOW())");

        Language language = languageRepository.save(Language.builder()
                .languageName("English " + uid)
                .build());
        registry.registerLanguage(language.getLanguageId());

        Certificate certificate = certificateRepository.save(Certificate.builder()
                .certificateSymbol("U " + uid)
                .certificateDescription("Universal")
                .build());
        registry.registerCertificate(certificate.getCertificateId());

        movie = movieRepository.save(Movie.builder()
                .movieTitle("Interstellar " + uid)
                .movieDescription("Sci-Fi Masterpiece")
                .build());
        registry.registerMovie(movie.getMovieId());

        projection = projectionRepository.save(Projection.builder()
                .projectionName("IMAX " + uid)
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
                .movieDuration(120) // 2 hours
                .releaseDate(LocalDate.of(2026, 10, 1))
                .build());
        registry.registerMovieRelease(movie.getMovieId(), 1L);

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate friday = today.with(TemporalAdjusters.next(DayOfWeek.FRIDAY));
        LocalDate thursday = friday.plusDays(6);

        schedule = scheduleRepository.save(Schedule.builder()
                .theatreId(theatre.getTheatreId())
                .fromDate(friday)
                .toDate(thursday)
                .bookingStartDate(today)
                .scheduleStatus(ScheduleStatus.ACTIVE)
                .build());
        registry.registerSchedule(schedule.getScheduleId());

        scheduleMovieReleaseRepository.save(ScheduleMovieRelease.builder()
                .id(new ScheduleMovieReleaseId(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId()))
                .schedule(schedule)
                .build());
        registry.registerScheduleMovieRelease(schedule.getScheduleId(), movie.getMovieId(), movieRelease.getId().getMovieReleaseId());
    }

    @Test
    @DisplayName("Host creates show via root endpoint, retrieves, updates, and deletes show")
    void showLifecycleViaRootEndpoint() throws Exception {
        LocalDate showDate = schedule.getFromDate();

        String createJson = String.format("""
                {
                    "scheduleId": %d,
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "10:00:00"
                }
                """,
                schedule.getScheduleId(),
                movie.getMovieId(),
                movieRelease.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                projection.getProjectionId(),
                showDate
        );

        // 1. Create show
        MvcResult createRes = mockMvc.perform(post("/api/shows")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.showId").isNumber())
                .andExpect(jsonPath("$.showStatus").value("SCHEDULED"))
                .andReturn();

        Long showId = extractId(createRes.getResponse().getContentAsString(), "showId");
        registry.registerShow(showId);
        registry.registerShowInventoryCache(showId);

        // 2. Customer gets show by ID
        mockMvc.perform(get("/api/shows/" + showId)
                        .with(customerAuth(customerUser.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showId").value(showId))
                .andExpect(jsonPath("$.auditoriumId").value(auditorium.getAuditoriumId()));

        // 3. Customer gets shows by schedule query
        mockMvc.perform(get("/api/shows?scheduleId=" + schedule.getScheduleId())
                        .with(customerAuth(customerUser.getUserId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].showId").value(showId));

        // 4. Host updates show
        String updateJson = String.format("""
                {
                    "scheduleId": %d,
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "13:00:00",
                    "showStatus": "SCHEDULED"
                }
                """,
                schedule.getScheduleId(),
                movie.getMovieId(),
                movieRelease.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                projection.getProjectionId(),
                showDate
        );

        mockMvc.perform(put("/api/shows/" + showId)
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.showStartTime").value("13:00:00"));

        // 5. Host deletes show
        mockMvc.perform(delete("/api/shows/" + showId)
                        .with(hostAuth(hostUser.getUserId())))
                .andExpect(status().isNoContent());

        assertThat(showRepository.findById(showId)).isEmpty();
    }

    @Test
    @DisplayName("Host creates show via schedule-scoped endpoint and detects overlap conflict 409")
    void showCreationWithOverlapConflict() throws Exception {
        LocalDate showDate = schedule.getFromDate();

        String show1Json = String.format("""
                {
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "10:00:00"
                }
                """,
                movie.getMovieId(),
                movieRelease.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                projection.getProjectionId(),
                showDate
        );

        // 1. Create first show [10:00 - 12:00)
        MvcResult show1Res = mockMvc.perform(post("/api/schedules/" + schedule.getScheduleId() + "/shows")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(show1Json))
                .andExpect(status().isCreated())
                .andReturn();
        Long show1Id = extractId(show1Res.getResponse().getContentAsString(), "showId");
        registry.registerShow(show1Id);
        registry.registerShowInventoryCache(show1Id);

        // 2. Attempt to create overlapping show [11:00 - 13:00) in same auditorium -> 409 Conflict
        String overlappingJson = String.format("""
                {
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "11:00:00"
                }
                """,
                movie.getMovieId(),
                movieRelease.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                projection.getProjectionId(),
                showDate
        );

        mockMvc.perform(post("/api/schedules/" + schedule.getScheduleId() + "/shows")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(overlappingJson))
                .andExpect(status().isConflict());

        // 3. Create non-overlapping adjacent show [12:00 - 14:00) touching boundary -> 201 Created
        String adjacentJson = String.format("""
                {
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "12:00:00"
                }
                """,
                movie.getMovieId(),
                movieRelease.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                projection.getProjectionId(),
                showDate
        );

        MvcResult adjacentRes = mockMvc.perform(post("/api/schedules/" + schedule.getScheduleId() + "/shows")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjacentJson))
                .andExpect(status().isCreated())
                .andReturn();
        Long adjacentShowId = extractId(adjacentRes.getResponse().getContentAsString(), "showId");
        registry.registerShow(adjacentShowId);
        registry.registerShowInventoryCache(adjacentShowId);
    }

    @Test
    @DisplayName("Customer cannot create show (403 Forbidden)")
    void customerCannotCreateShow() throws Exception {
        LocalDate showDate = schedule.getFromDate();

        String createJson = String.format("""
                {
                    "scheduleId": %d,
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "10:00:00"
                }
                """,
                schedule.getScheduleId(),
                movie.getMovieId(),
                movieRelease.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                projection.getProjectionId(),
                showDate
        );

        mockMvc.perform(post("/api/shows")
                        .with(customerAuth(customerUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Mismatched scheduleId in path and body returns 400 Bad Request")
    void mismatchedScheduleIdReturns400() throws Exception {
        LocalDate showDate = schedule.getFromDate();

        String mismatchedJson = String.format("""
                {
                    "scheduleId": 999999,
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "10:00:00"
                }
                """,
                movie.getMovieId(),
                movieRelease.getId().getMovieReleaseId(),
                auditorium.getAuditoriumId(),
                projection.getProjectionId(),
                showDate
        );

        mockMvc.perform(post("/api/schedules/" + schedule.getScheduleId() + "/shows")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mismatchedJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Creating show for auditorium without seats fails with 409 Conflict")
    void createShowInEmptyAuditoriumFailsWithConflict() throws Exception {
        Auditorium emptyAudi = auditoriumRepository.save(Auditorium.builder()
                .theatre(theatre)
                .auditoriumName("Empty Audi")
                .rows(5)
                .columns(5)
                .build());
        registry.registerAuditorium(emptyAudi.getAuditoriumId());

        LocalDate showDate = schedule.getFromDate();
        String createJson = String.format("""
                {
                    "scheduleId": %d,
                    "movieId": %d,
                    "movieReleaseId": %d,
                    "auditoriumId": %d,
                    "projectionId": %d,
                    "showDate": "%s",
                    "showStartTime": "12:00:00"
                }
                """,
                schedule.getScheduleId(),
                movie.getMovieId(),
                movieRelease.getId().getMovieReleaseId(),
                emptyAudi.getAuditoriumId(),
                projection.getProjectionId(),
                showDate
        );

        mockMvc.perform(post("/api/shows")
                        .with(hostAuth(hostUser.getUserId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createJson))
                .andExpect(status().isConflict());
    }
}

